export interface ParsedConfigPreview {
  ok: boolean;
  error?: string;
  protocol?: string;
  name?: string;
  address?: string;
  port?: number;
  transport?: string;
  security?: string;
  sni?: string;
  flow?: string;
  warnings?: string[];
  extraFields?: Record<string, string>;
  xrayOutboundJson?: string;
}

const KNOWN_TRANSPORTS = new Set(['tcp', 'raw', 'ws', 'websocket', 'grpc', 'httpupgrade']);
const KNOWN_SECURITIES = new Set(['none', 'tls', 'reality']);
const KNOWN_XRAY_OUTBOUNDS = new Set([
  'vless', 'vmess', 'trojan', 'shadowsocks', 'socks', 'http',
  'freedom', 'blackhole', 'dns', 'loopback', 'wireguard',
]);
const KNOWN_SS_METHODS = new Set([
  'aes-128-gcm', 'aes-256-gcm', 'chacha20-ietf-poly1305',
  '2022-blake3-aes-128-gcm', '2022-blake3-aes-256-gcm',
  '2022-blake3-chacha20-poly1305', 'xchacha20-ietf-poly1305', 'none', 'plain',
]);
const KNOWN_VMESS_CIPHERS = new Set(['auto', 'aes-128-gcm', 'chacha20-poly1305', 'none', 'zero']);
const KNOWN_VLESS_FLOWS = new Set(['xtls-rprx-vision', 'xtls-rprx-vision-udp443']);

function percentDecodeStrict(value: string): string {
  if (!value || !value.includes('%')) return value;
  try {
    return decodeURIComponent(value);
  } catch {
    return value;
  }
}

function splitFragment(raw: string): [string, string] {
  const idx = raw.indexOf('#');
  return idx >= 0 ? [raw.slice(0, idx), raw.slice(idx + 1)] : [raw, ''];
}

function stripIpv6Brackets(host: string): string {
  return host.startsWith('[') && host.endsWith(']') ? host.slice(1, -1) : host;
}

function decodeBase64Flexible(input: string): string | null {
  try {
    const cleaned = input.replace(/^\uFEFF/, '').trim().replace(/\s+/g, '').replace(/-/g, '+').replace(/_/g, '/');
    if (!cleaned) return null;
    const pad = cleaned.length % 4;
    const padded = pad === 2 ? `${cleaned}==` : pad === 3 ? `${cleaned}=` : cleaned;
    const binary = atob(padded);
    const bytes = Uint8Array.from(binary, (c) => c.charCodeAt(0));
    return new TextDecoder('utf-8', {fatal: true}).decode(bytes);
  } catch {
    return null;
  }
}

function parseQueryStrict(rawQuery: string): Record<string, string> {
  const out: Record<string, string> = {};
  const q = rawQuery.replace(/^\?/, '');
  if (!q) return out;
  for (const pair of q.split('&')) {
    if (!pair) continue;
    const eq = pair.indexOf('=');
    if (eq === -1) out[percentDecodeStrict(pair)] = '';
    else out[percentDecodeStrict(pair.slice(0, eq))] = percentDecodeStrict(pair.slice(eq + 1));
  }
  return out;
}

function normalizeTransport(rawType?: string): string | null {
  const v = (rawType ?? 'tcp').trim().toLowerCase() || 'tcp';
  if (!KNOWN_TRANSPORTS.has(v)) return null;
  if (v === 'raw') return 'tcp';
  if (v === 'websocket') return 'ws';
  return v;
}

function normalizeSecurity(rawSec?: string): string | null {
  const v = (rawSec ?? 'none').trim().toLowerCase() || 'none';
  if (!KNOWN_SECURITIES.has(v)) return null;
  return v;
}

function splitHostPort(hostPort: string): [string, number] | null {
  if (hostPort.startsWith('[')) {
    const close = hostPort.indexOf(']');
    if (close <= 1) return null;
    const rest = hostPort.slice(close + 1);
    if (!rest.startsWith(':')) return null;
    const port = Number(rest.slice(1));
    if (!Number.isInteger(port) || port < 1 || port > 65535) return null;
    return [hostPort.slice(1, close), port];
  }
  const colon = hostPort.lastIndexOf(':');
  if (colon <= 0) return null;
  const port = Number(hostPort.slice(colon + 1));
  if (!Number.isInteger(port) || port < 1 || port > 65535) return null;
  return [hostPort.slice(0, colon), port];
}

export function inspectConfigUri(raw: string): ParsedConfigPreview {
  const trimmed = raw.replace(/^\uFEFF/, '').trim();
  if (!trimmed) return {ok: false, error: 'Configuration input is empty.'};

  if (trimmed.startsWith('{')) {
    try {
      const obj = JSON.parse(trimmed);
      const outbounds = Array.isArray(obj.outbounds) ? obj.outbounds : null;
      if (!outbounds || outbounds.length === 0) {
        return {ok: false, error: "Xray JSON is missing a non-empty 'outbounds' array."};
      }
      const primary = outbounds[0];
      const proto = String(primary?.protocol || '').toLowerCase();
      if (!proto) return {ok: false, error: "Primary outbound is missing 'protocol'."};
      if (!KNOWN_XRAY_OUTBOUNDS.has(proto)) {
        return {ok: false, error: `Unsupported Xray outbound protocol '${proto}'. Refusing to convert it.`};
      }
      const warnings: string[] = [];
      if (trimmed.includes('geoip:') || trimmed.includes('geosite:')) {
        warnings.push('Raw JSON references geoip:/geosite: databases; ensure asset files are present.');
      }
      const rawAddr = primary?.settings?.vnext?.[0]?.address || primary?.settings?.servers?.[0]?.address || 'custom-json';
      return {
        ok: true,
        protocol: 'Xray JSON',
        name: obj.remarks || primary.tag || 'Xray JSON Config',
        address: stripIpv6Brackets(String(rawAddr)),
        port: Number(primary?.settings?.vnext?.[0]?.port || primary?.settings?.servers?.[0]?.port || 443),
        transport: primary?.streamSettings?.network || 'tcp',
        security: primary?.streamSettings?.security || 'none',
        sni: primary?.streamSettings?.tlsSettings?.serverName || primary?.streamSettings?.realitySettings?.serverName,
        warnings,
        extraFields: {outboundProtocol: proto},
        xrayOutboundJson: JSON.stringify(primary, null, 2),
      };
    } catch (e) {
      return {ok: false, error: `Invalid JSON: ${(e as Error).message}`};
    }
  }

  const lower = trimmed.toLowerCase();

  if (lower.startsWith('vmess://')) {
    const decoded = decodeBase64Flexible(trimmed.slice(8));
    if (!decoded) return {ok: false, error: 'VMess payload is not valid Base64.'};
    try {
      const j = JSON.parse(decoded);
      if (!j.add || !j.port || !j.id) {
        return {ok: false, error: "VMess JSON requires 'add', 'port', and 'id'."};
      }
      const port = Number(j.port);
      if (!Number.isInteger(port) || port < 1 || port > 65535) {
        return {ok: false, error: 'VMess JSON has invalid port.'};
      }
      const transport = normalizeTransport(j.net);
      if (!transport) {
        return {ok: false, error: `Unsupported VMess transport '${j.net}'. Preserved without converting to TCP.`, extraFields: {net: String(j.net)}};
      }
      const security = normalizeSecurity(j.tls);
      if (!security) {
        return {ok: false, error: `Unsupported VMess security '${j.tls}'. Refusing to downgrade security.`, extraFields: {tls: String(j.tls)}};
      }
      if (security === 'reality' && !j.pbk) {
        return {ok: false, error: 'REALITY security requires a public key (pbk).'};
      }
      const cipher = String(j.scy || 'auto').toLowerCase();
      if (!KNOWN_VMESS_CIPHERS.has(cipher)) {
        return {ok: false, error: `Unsupported VMess security cipher '${cipher}'.`};
      }
      const known = new Set(['v', 'ps', 'add', 'port', 'id', 'aid', 'scy', 'net', 'type', 'host', 'path', 'tls', 'sni', 'alpn', 'fp', 'pbk', 'sid', 'spx', 'insecure', 'allowInsecure']);
      const extraFields: Record<string, string> = {};
      Object.entries(j).forEach(([k, v]) => {
        if (!known.has(k)) extraFields[k] = typeof v === 'string' ? v : JSON.stringify(v);
      });
      const warnings = Object.keys(extraFields).length > 0
        ? [`Preserved ${Object.keys(extraFields).length} extra VMess field(s): ${Object.keys(extraFields).sort().join(', ')}.`]
        : [];
      const host = stripIpv6Brackets(String(j.add));
      const outbound = {
        tag: 'proxy',
        protocol: 'vmess',
        settings: {
          vnext: [{address: host, port, users: [{id: '[REDACTED_UUID]', alterId: Number(j.aid || 0), security: cipher}]}],
        },
        streamSettings: {
          network: transport,
          security,
          ...(transport === 'ws' ? {wsSettings: {path: j.path || '/', ...(j.host ? {headers: {Host: j.host}} : {})}} : {}),
          ...(transport === 'grpc' ? {grpcSettings: {serviceName: j.path || '', multiMode: j.type === 'multi', ...(j.host ? {authority: j.host} : {})}} : {}),
          ...(transport === 'httpupgrade' ? {httpupgradeSettings: {path: j.path || '/', ...(j.host ? {host: j.host} : {})}} : {}),
          ...(security === 'tls' ? {tlsSettings: {allowInsecure: j.allowInsecure === '1' || j.allowInsecure === true || j.insecure === '1', ...(j.sni ? {serverName: j.sni} : {}), ...(j.fp ? {fingerprint: j.fp} : {})}} : {}),
          ...(security === 'reality' ? {realitySettings: {show: false, fingerprint: j.fp || 'chrome', serverName: j.sni || '', publicKey: '[REDACTED_PBK]', shortId: j.sid || '', spiderX: j.spx || '/'}} : {}),
        },
      };
      return {
        ok: true,
        protocol: 'VMess',
        name: j.ps || `${host}:${port}`,
        address: host,
        port,
        transport,
        security,
        sni: j.sni || undefined,
        warnings,
        extraFields,
        xrayOutboundJson: JSON.stringify(outbound, null, 2),
      };
    } catch (e) {
      return {ok: false, error: `Invalid VMess JSON: ${(e as Error).message}`};
    }
  }

  if (lower.startsWith('vless://') || lower.startsWith('trojan://') || lower.startsWith('socks://') || lower.startsWith('socks5://') || lower.startsWith('http://') || lower.startsWith('https://')) {
    try {
      const [base, rawFrag] = splitFragment(trimmed);
      const url = new URL(base);
      if ((lower.startsWith('http://') || lower.startsWith('https://')) && url.pathname && url.pathname !== '/' && !url.port && !url.username) {
        return {ok: false, error: 'This URL looks like a subscription link rather than an HTTP proxy. Add it in Subscriptions.'};
      }
      const host = stripIpv6Brackets(url.hostname);
      if (!host) return {ok: false, error: 'URI is missing hostname.'};
      const port = Number(url.port) || (lower.startsWith('https://') ? 443 : lower.startsWith('http://') ? 80 : 0);
      if (!Number.isInteger(port) || port < 1 || port > 65535) {
        return {ok: false, error: 'URI has invalid or missing port.'};
      }
      const q = parseQueryStrict(url.search);
      const protocol = lower.startsWith('vless://')
        ? 'VLESS'
        : lower.startsWith('trojan://')
          ? 'Trojan'
          : lower.startsWith('socks')
            ? 'SOCKS'
            : 'HTTP';

      if (protocol === 'VLESS' && !url.username) return {ok: false, error: 'VLESS URI is missing UUID.'};
      if (protocol === 'Trojan' && !url.username) return {ok: false, error: 'Trojan URI is missing password.'};

      const transport = normalizeTransport(q.type);
      if (!transport) {
        return {ok: false, error: `Unsupported transport '${q.type}'. Preserved without converting to TCP.`, extraFields: {type: q.type}};
      }
      const defaultSec = protocol === 'Trojan' || lower.startsWith('https://') ? 'tls' : 'none';
      const security = normalizeSecurity(q.security ?? defaultSec);
      if (!security) {
        return {ok: false, error: `Unsupported security mode '${q.security}'. Refusing to downgrade security.`, extraFields: {security: q.security}};
      }
      if (protocol === 'VLESS' && q.encryption && q.encryption !== 'none') {
        return {ok: false, error: `Unsupported VLESS encryption '${q.encryption}'. Official Xray-core VLESS requires 'none'.`};
      }
      if (protocol === 'VLESS' && q.flow && !KNOWN_VLESS_FLOWS.has(q.flow)) {
        return {ok: false, error: `Unsupported VLESS flow '${q.flow}'.`};
      }
      if (security === 'reality' && !q.pbk) {
        return {ok: false, error: 'REALITY security requires a public key (pbk).'};
      }

      const known = new Set(['type', 'security', 'encryption', 'flow', 'sni', 'alpn', 'fp', 'pbk', 'sid', 'spx', 'path', 'host', 'serviceName', 'mode', 'headerType', 'authority', 'allowInsecure', 'insecure']);
      const extraFields: Record<string, string> = {};
      Object.entries(q).forEach(([k, v]) => {
        if (!known.has(k)) extraFields[k] = v;
      });
      const warnings = Object.keys(extraFields).length > 0
        ? [`Preserved ${Object.keys(extraFields).length} extra parameter(s): ${Object.keys(extraFields).sort().join(', ')}.`]
        : [];
      const outbound = {
        tag: 'proxy',
        protocol: protocol.toLowerCase(),
        settings: protocol === 'VLESS'
          ? {vnext: [{address: host, port, users: [{id: '[REDACTED_UUID]', encryption: q.encryption || 'none', ...(q.flow ? {flow: q.flow} : {})}]}]}
          : protocol === 'Trojan'
            ? {servers: [{address: host, port, password: '[REDACTED]', ...(q.flow ? {flow: q.flow} : {})}]}
            : {servers: [{address: host, port}]},
        streamSettings: {
          network: transport,
          security,
          ...(security === 'reality' ? {realitySettings: {show: false, fingerprint: q.fp || 'chrome', serverName: q.sni || '', publicKey: '[REDACTED_PBK]', shortId: q.sid || '', spiderX: q.spx || '/'}} : {}),
          ...(security === 'tls' ? {tlsSettings: {allowInsecure: q.allowInsecure === '1' || q.insecure === '1', serverName: q.sni || host, ...(q.fp ? {fingerprint: q.fp} : {}), ...(q.alpn ? {alpn: q.alpn.split(',').map((s) => s.trim()).filter(Boolean)} : {})}} : {}),
          ...(transport === 'ws' ? {wsSettings: {path: q.path || '/', ...(q.host ? {headers: {Host: q.host}} : {})}} : {}),
          ...(transport === 'grpc' ? {grpcSettings: {serviceName: q.serviceName || '', multiMode: q.mode === 'multi', ...(q.authority ? {authority: q.authority} : {})}} : {}),
          ...(transport === 'httpupgrade' ? {httpupgradeSettings: {path: q.path || '/', ...(q.host ? {host: q.host} : {})}} : {}),
        },
      };
      return {
        ok: true,
        protocol,
        name: percentDecodeStrict(rawFrag) || `${host}:${port}`,
        address: host,
        port,
        transport,
        security,
        sni: q.sni || (protocol === 'Trojan' ? host : undefined),
        flow: q.flow || undefined,
        warnings,
        extraFields,
        xrayOutboundJson: JSON.stringify(outbound, null, 2),
      };
    } catch (e) {
      return {ok: false, error: `Invalid URI syntax: ${(e as Error).message}`};
    }
  }

  if (lower.startsWith('ss://')) {
    try {
      const [base, rawFrag] = splitFragment(trimmed);
      const noScheme = base.slice(5);
      const qIdx = noScheme.indexOf('?');
      const main = qIdx >= 0 ? noScheme.slice(0, qIdx) : noScheme;
      const params = qIdx >= 0 ? parseQueryStrict(noScheme.slice(qIdx + 1)) : {};

      let method = '';
      let password = '';
      let hostPort: [string, number] | null = null;

      if (main.includes('@')) {
        const at = main.indexOf('@');
        const userInfo = main.slice(0, at);
        hostPort = splitHostPort(main.slice(at + 1));
        const decoded = userInfo.includes(':') ? percentDecodeStrict(userInfo) : decodeBase64Flexible(percentDecodeStrict(userInfo));
        if (!decoded || !decoded.includes(':')) return {ok: false, error: 'Shadowsocks credentials must be method:password.'};
        const sep = decoded.indexOf(':');
        method = decoded.slice(0, sep);
        password = decoded.slice(sep + 1);
      } else {
        const decoded = decodeBase64Flexible(main);
        if (!decoded || !decoded.includes('@')) return {ok: false, error: 'Legacy Shadowsocks URI is invalid Base64.'};
        const at = decoded.lastIndexOf('@');
        const creds = decoded.slice(0, at);
        hostPort = splitHostPort(decoded.slice(at + 1));
        const sep = creds.indexOf(':');
        if (sep <= 0) return {ok: false, error: 'Shadowsocks credentials must be method:password.'};
        method = creds.slice(0, sep);
        password = creds.slice(sep + 1);
      }
      if (!hostPort) return {ok: false, error: 'Shadowsocks host:port is invalid.'};
      if (!KNOWN_SS_METHODS.has(method.toLowerCase())) {
        return {ok: false, error: `Unsupported Shadowsocks method '${method}'.`};
      }
      if (!password) return {ok: false, error: 'Shadowsocks requires a password.'};
      if (params.plugin) {
        return {ok: false, error: `Shadowsocks SIP003 plugin '${params.plugin}' is not natively supported by Xray-core without external plugin binary. Preserved safely.`, extraFields: params};
      }
      const [host, port] = hostPort;
      return {
        ok: true,
        protocol: 'Shadowsocks',
        name: percentDecodeStrict(rawFrag) || `${host}:${port}`,
        address: host,
        port,
        transport: 'tcp',
        security: 'none',
        extraFields: params,
        xrayOutboundJson: JSON.stringify({
          tag: 'proxy',
          protocol: 'shadowsocks',
          settings: {servers: [{address: host, port, method, password: '[REDACTED]'}]},
        }, null, 2),
      };
    } catch (e) {
      return {ok: false, error: `Invalid Shadowsocks link: ${(e as Error).message}`};
    }
  }

  const schemeMatch = trimmed.match(/^([a-zA-Z][a-zA-Z0-9+.-]*):\/\//);
  return {
    ok: false,
    error: schemeMatch
      ? `Unsupported protocol scheme '${schemeMatch[1].toLowerCase()}://'. Refusing to convert it to another protocol.`
      : 'Unsupported configuration format.',
  };
}
