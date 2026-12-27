package xraybridge

import (
	"bytes"
	"context"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"os"
	"strings"
	"sync"
	"syscall"
	"time"

	xnet "github.com/xtls/xray-core/common/net"
	"github.com/xtls/xray-core/core"
	"github.com/xtls/xray-core/features/stats"
	_ "github.com/xtls/xray-core/main/distro/all"
	"github.com/xtls/xray-core/transport/internet"
)

// SocketProtector is implemented in Kotlin and backed by Android VpnService.protect(fd).
// Every outbound socket opened by Xray-core must pass through ProtectSocket so traffic
// never loops back into the TUN interface.
type SocketProtector interface {
	ProtectSocket(fd int64) bool
}

// EventListener receives lifecycle and diagnostic events from Xray-core.
// Implementations must not log secrets (UUIDs, passwords, keys, tokens).
type EventListener interface {
	OnStateChanged(state string, detail string)
	OnLog(level string, message string)
}

var (
	envOnce        sync.Once
	protectorMu    sync.RWMutex
	activeProtect  SocketProtector
	controllerInit sync.Once
	controllerErr  error
)

// InitEnv configures the asset directory (geoip.dat / geosite.dat) and XUDP base key.
func InitEnv(assetDir string, xudpBaseKey string) error {
	var initErr error
	envOnce.Do(func() {
		if assetDir != "" {
			if err := os.MkdirAll(assetDir, 0o700); err != nil {
				initErr = fmt.Errorf("create asset dir: %w", err)
				return
			}
			if err := os.Setenv("xray.location.asset", assetDir); err != nil {
				initErr = fmt.Errorf("set xray.location.asset: %w", err)
				return
			}
		}
		if xudpBaseKey != "" {
			if err := os.Setenv("xray.xudp.basekey", xudpBaseKey); err != nil {
				initErr = fmt.Errorf("set xray.xudp.basekey: %w", err)
				return
			}
		}
	})
	return initErr
}

// RegisterSocketProtector binds Android VpnService.protect(fd) to all Xray outbound
// and listener sockets. Call before starting the Xray instance.
func RegisterSocketProtector(protector SocketProtector) error {
	protectorMu.Lock()
	activeProtect = protector
	protectorMu.Unlock()

	controllerInit.Do(func() {
		protectFn := func(network, address string, c syscall.RawConn) error {
			protectorMu.RLock()
			p := activeProtect
			protectorMu.RUnlock()
			if p == nil {
				return nil
			}
			var protectFailure error
			ctrlErr := c.Control(func(fd uintptr) {
				if !p.ProtectSocket(int64(fd)) {
					protectFailure = fmt.Errorf("VpnService.protect returned false for fd %d", fd)
				}
			})
			if ctrlErr != nil {
				return ctrlErr
			}
			return protectFailure
		}
		if err := internet.RegisterDialerController(protectFn); err != nil {
			controllerErr = fmt.Errorf("register dialer controller: %w", err)
			return
		}
		if err := internet.RegisterListenerController(protectFn); err != nil {
			controllerErr = fmt.Errorf("register listener controller: %w", err)
			return
		}
	})
	return controllerErr
}

// ClearSocketProtector detaches the active VpnService protector when the VPN stops.
func ClearSocketProtector() {
	protectorMu.Lock()
	activeProtect = nil
	protectorMu.Unlock()
}

// GetVersion returns the compiled official Xray-core version string.
func GetVersion() string {
	return core.Version()
}

// ValidateConfig parses an Xray JSON configuration through the real Xray-core loader
// without starting listeners or opening sockets.
func ValidateConfig(configJson string) error {
	if strings.TrimSpace(configJson) == "" {
		return errors.New("configuration JSON is empty")
	}
	_, err := core.LoadConfig("json", bytes.NewBufferString(configJson))
	if err != nil {
		return fmt.Errorf("invalid xray config: %w", err)
	}
	return nil
}

// Controller manages a single running Xray-core instance safely across threads.
type Controller struct {
	mu       sync.Mutex
	instance *core.Instance
	listener EventListener
}

// NewController constructs a new Xray lifecycle controller.
func NewController(listener EventListener) *Controller {
	return &Controller{listener: listener}
}

// Start loads and boots Xray-core using the supplied JSON configuration.
func (c *Controller) Start(configJson string) error {
	c.mu.Lock()
	defer c.mu.Unlock()

	if c.instance != nil {
		return errors.New("xray instance is already running")
	}
	if strings.TrimSpace(configJson) == "" {
		return errors.New("configuration JSON is empty")
	}

	cfg, err := core.LoadConfig("json", bytes.NewBufferString(configJson))
	if err != nil {
		c.emitLog("ERROR", "Failed to parse Xray configuration")
		return fmt.Errorf("load config: %w", err)
	}

	instance, err := core.New(cfg)
	if err != nil {
		c.emitLog("ERROR", "Failed to create Xray instance")
		return fmt.Errorf("create instance: %w", err)
	}

	if err := instance.Start(); err != nil {
		_ = instance.Close()
		c.emitLog("ERROR", "Failed to start Xray instance")
		return fmt.Errorf("start instance: %w", err)
	}

	c.instance = instance
	c.emitState("RUNNING", core.Version())
	c.emitLog("INFO", "Xray-core started successfully")
	return nil
}

// Stop gracefully shuts down the active Xray instance and releases sockets/goroutines.
func (c *Controller) Stop() error {
	c.mu.Lock()
	defer c.mu.Unlock()

	if c.instance == nil {
		return nil
	}

	inst := c.instance
	c.instance = nil
	err := inst.Close()
	if err != nil {
		c.emitLog("WARN", "Xray-core close returned error: "+err.Error())
	} else {
		c.emitLog("INFO", "Xray-core stopped cleanly")
	}
	c.emitState("STOPPED", "")
	return err
}

// IsRunning reports whether an Xray-core instance is actively loaded.
func (c *Controller) IsRunning() bool {
	c.mu.Lock()
	defer c.mu.Unlock()
	return c.instance != nil
}

// QueryStats returns the cumulative counter value (bytes) for an Xray stats counter name,
// e.g. "outbound>>>proxy>>>traffic>>>uplink" or "outbound>>>proxy>>>traffic>>>downlink".
// Returns 0 when stats are unavailable or the counter has not been registered yet.
func (c *Controller) QueryStats(counterName string) int64 {
	c.mu.Lock()
	inst := c.instance
	c.mu.Unlock()

	if inst == nil || counterName == "" {
		return 0
	}
	raw := inst.GetFeature(stats.ManagerType())
	if raw == nil {
		return 0
	}
	manager, ok := raw.(stats.Manager)
	if !ok {
		return 0
	}
	counter := manager.GetCounter(counterName)
	if counter == nil {
		return 0
	}
	return counter.Value()
}

// MeasureActiveDelay performs a real HTTP HEAD/GET probe through the currently running
// Xray instance without binding any local port. Returns elapsed milliseconds.
func (c *Controller) MeasureActiveDelay(targetUrl string, timeoutMs int64) (int64, error) {
	c.mu.Lock()
	inst := c.instance
	c.mu.Unlock()

	if inst == nil {
		return -1, errors.New("xray instance is not running")
	}
	return measureDelayWithInstance(inst, targetUrl, timeoutMs)
}

// MeasureOutboundDelay boots an isolated, portless Xray instance for the provided JSON
// config, performs a real HTTPS probe through its outbound via core.Dial, measures RTT
// in milliseconds, and immediately closes the instance.
func MeasureOutboundDelay(configJson string, targetUrl string, timeoutMs int64) (int64, error) {
	if strings.TrimSpace(configJson) == "" {
		return -1, errors.New("configuration JSON is empty")
	}
	cfg, err := core.LoadConfig("json", bytes.NewBufferString(configJson))
	if err != nil {
		return -1, fmt.Errorf("load probe config: %w", err)
	}
	inst, err := core.New(cfg)
	if err != nil {
		return -1, fmt.Errorf("create probe instance: %w", err)
	}
	defer func() { _ = inst.Close() }()

	if err := inst.Start(); err != nil {
		return -1, fmt.Errorf("start probe instance: %w", err)
	}
	return measureDelayWithInstance(inst, targetUrl, timeoutMs)
}

func measureDelayWithInstance(inst *core.Instance, targetUrl string, timeoutMs int64) (int64, error) {
	if targetUrl == "" {
		targetUrl = "https://www.gstatic.com/generate_204"
	}
	if timeoutMs <= 0 {
		timeoutMs = 5000
	}
	timeout := time.Duration(timeoutMs) * time.Millisecond
	ctx, cancel := context.WithTimeout(context.Background(), timeout)
	defer cancel()

	transport := &http.Transport{
		DisableKeepAlives: true,
		DialContext: func(dialCtx context.Context, network, addr string) (net.Conn, error) {
			dest, err := xnet.ParseDestination(fmt.Sprintf("%s:%s", network, addr))
			if err != nil {
				return nil, err
			}
			return core.Dial(dialCtx, inst, dest)
		},
		TLSHandshakeTimeout: timeout,
	}
	defer transport.CloseIdleConnections()

	client := &http.Client{
		Transport: transport,
		Timeout:   timeout,
		CheckRedirect: func(req *http.Request, via []*http.Request) error {
			return http.ErrUseLastResponse
		},
	}

	req, err := http.NewRequestWithContext(ctx, http.MethodGet, targetUrl, nil)
	if err != nil {
		return -1, err
	}

	start := time.Now()
	resp, err := client.Do(req)
	if err != nil {
		return -1, fmt.Errorf("probe failed: %w", err)
	}
	defer resp.Body.Close()
	_, _ = io.Copy(io.Discard, io.LimitReader(resp.Body, 4096))

	if resp.StatusCode >= 400 {
		return -1, fmt.Errorf("probe returned HTTP %d", resp.StatusCode)
	}

	elapsed := time.Since(start).Milliseconds()
	if elapsed < 1 {
		elapsed = 1
	}
	return elapsed, nil
}

func (c *Controller) emitState(state string, detail string) {
	if c.listener != nil {
		c.listener.OnStateChanged(state, detail)
	}
}

func (c *Controller) emitLog(level string, message string) {
	if c.listener != nil {
		c.listener.OnLog(level, message)
	}
}
