package xraybridge

import "testing"

func TestGetVersionNonEmpty(t *testing.T) {
	v := GetVersion()
	if v == "" {
		t.Fatal("expected non-empty Xray-core version")
	}
}

func TestValidateConfigRejectsEmpty(t *testing.T) {
	if err := ValidateConfig(""); err == nil {
		t.Fatal("expected error for empty config")
	}
}

func TestValidateConfigAcceptsMinimalFreedom(t *testing.T) {
	cfg := `{
		"inbounds": [{"tag":"socks","listen":"127.0.0.1","port":10808,"protocol":"socks"}],
		"outbounds": [{"tag":"direct","protocol":"freedom"}]
	}`
	if err := ValidateConfig(cfg); err != nil {
		t.Fatalf("expected valid config, got: %v", err)
	}
}
