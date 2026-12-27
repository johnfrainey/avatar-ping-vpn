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

function decodeBase64Flexible(input: string): string | null {
  try {
    const cleaned = input.trim().replace(/\s+/g, '').replace(/-/g, '+').replace(/_/g, '/');
    const pad = cleaned.length % 4;
    const padded = pad === 2 ? `${cleaned}==` : pad === 3 ? `${cleaned}=` : cleaned;
    return decodeURIComponent(escape(atob(padded)));
  } catch {
    return null;
  }
}

function parseQuery(rawQuery: string): Record<string, string> {
  const out: Record<string, string> = {};
  if (!rawQuery) return out;
  const params = new URLSearchParams(rawQuery);
  params.forEach((v, k) => {
    out[k] = v;
  });
  return out;
}

export function inspectConfigUri(raw: string): ParsedConfigPreview {
  const trimmed = raw.trim();
  if (!trimmed) return {ok: false, error: 'Paste a configuration URI or Xray JSON.'};

  if (trimmed.startsWith('{')) {
    try {
      const obj = JSON.parse(trimmed);
      const outbounds = Array.isArray(obj.outbounds) ? obj.outbounds : null;
      if (!outbounds || outbounds.length === 0) {
        return {ok: false, error: "Xray JSON is missing a non-empty 'outbounds' array."};
      }
      const primary = outbounds[0];
      return {
        ok: true,
        protocol: 'Xray JSON',
        name: obj.remarks || primary.tag || 'Xray JSON Config',
        address: primary?.settings?.vnext?.[0]?.address || primary?.settings?.servers?.[0]?.address || 'custom-json',
        port: primary?.settings?.vnext?.[0]?.port || primary?.settings?.servers?.[0]?.port || 443,
        transport: primary?.streamSettings?.network || 'tcp',
        security: primary?.streamSettings?.security || 'none',
        sni: primary?.streamSettings?.tlsSettings?.serverName || primary?.streamSettings?.realitySettings?.serverName,
        xrayOutboundJson: JSON.stringify(primary, null, 2),
      };
    } catch (e) {
      return {ok: false, error: `Invalid JSON: ${(e as Error).message}`};
    }
  }

  const lower = trimmed.toLowerCase();
  const warnings: string[] = [];

  if (lower.startsWith('vmess://')) {
    const decoded = decodeBase64Flexible(trimmed.slice(8));
    if (!decoded) return {ok: false, error: 'VMess Base64 payload could not be decoded.'};
    try {
      const j = JSON.parse(decoded);
      if (!j.add || !j.port || !j.id) {
        return {ok: false, error: "VMess JSON requires 'add', 'port', and 'id'."};
      }
      const outbound = {
        tag: 'proxy',
        protocol: 'vmess',
        settings: {
          vnext: [{address: j.add, port: Number(j.port), users: [{id: '[REDACTED_UUID]', alterId: Number(j.aid || 0), security: j.scy || 'auto'}]}],
        },
        streamSettings: {
          network: j.net || 'tcp',
          security: j.tls === 'tls' ? 'tls' : j.tls === 'reality' ? 'reality' : 'none',
          ...(j.net === 'ws' ? {wsSettings: {path: j.path || '/', ...(j.host ? {headers: {Host: j.host}} : {})}} : {}),
          ...(j.tls === 'tls' && j.sni ? {tlsSettings: {serverName: j.sni, ...(j.fp ? {fingerprint: j.fp} : {})}} : {}),
        },
      };
      return {
        ok: true,
        protocol: 'VMess',
        name: j.ps || `${j.add}:${j.port}`,
        address: j.add,
        port: Number(j.port),
        transport: j.net || 'tcp',
        security: j.tls || 'none',
        sni: j.sni || undefined,
        warnings,
        xrayOutboundJson: JSON.stringify(outbound, null, 2),
      };
    } catch (e) {
      return {ok: false, error: `Invalid VMess JSON: ${(e as Error).message}`};
    }
  }

  if (lower.startsWith('vless://') || lower.startsWith('trojan://') || lower.startsWith('socks://') || lower.startsWith('socks5://') || lower.startsWith('http://') || lower.startsWith('https://')) {
    try {
      const url = new URL(trimmed);
      if (!url.hostname || !url.port) {
        if (!lower.startsWith('http://') && !lower.startsWith('https://')) {
          return {ok: false, error: 'URI must include hostname and port.'};
        }
      }
      const q = parseQuery(url.search);
      const protocol = lower.startsWith('vless://')
        ? 'VLESS'
        : lower.startsWith('trojan://')
          ? 'Trojan'
          : lower.startsWith('socks')
            ? 'SOCKS'
            : 'HTTP';
      const security = q.security || (protocol === 'Trojan' || lower.startsWith('https://') ? 'tls' : 'none');
      if (protocol === 'VLESS' && security === 'reality' && !q.pbk) {
        return {ok: false, error: 'VLESS REALITY link is missing public key (pbk).'};
      }
      const known = new Set(['type', 'security', 'encryption', 'flow', 'sni', 'alpn', 'fp', 'pbk', 'sid', 'spx', 'path', 'host', 'serviceName', 'mode', 'headerType', 'allowInsecure', 'insecure']);
      const extraFields: Record<string, string> = {};
      Object.entries(q).forEach(([k, v]) => {
        if (!known.has(k)) extraFields[k] = v;
      });
      const port = Number(url.port) || (lower.startsWith('https://') ? 443 : 80);
      const network = q.type || 'tcp';
      if (!['tcp', 'raw', 'ws', 'websocket', 'grpc', 'httpupgrade'].includes(network.toLowerCase())) {
        warnings.push(`Unsupported transport '${network}' preserved in extraFields.`);
      }
      const outbound = {
        tag: 'proxy',
        protocol: protocol.toLowerCase(),
        settings: protocol === 'VLESS'
          ? {vnext: [{address: url.hostname, port, users: [{id: '[REDACTED_UUID]', encryption: q.encryption || 'none', ...(q.flow ? {flow: q.flow} : {})}]}]}
          : protocol === 'Trojan'
            ? {servers: [{address: url.hostname, port, password: '[REDACTED]', ...(q.flow ? {flow: q.flow} : {})}]}
            : {servers: [{address: url.hostname, port}]},
        streamSettings: {
          network,
          security,
          ...(security === 'reality' ? {realitySettings: {fingerprint: q.fp || 'chrome', serverName: q.sni || '', publicKey: '[REDACTED_PBK]', shortId: q.sid || ''}} : {}),
          ...(security === 'tls' ? {tlsSettings: {serverName: q.sni || url.hostname, ...(q.fp ? {fingerprint: q.fp} : {}), ...(q.alpn ? {alpn: q.alpn.split(',')} : {})}} : {}),
          ...(network === 'ws' ? {wsSettings: {path: q.path || '/', ...(q.host ? {headers: {Host: q.host}} : {})}} : {}),
          ...(network === 'grpc' ? {grpcSettings: {serviceName: q.serviceName || '', multiMode: q.mode === 'multi'}} : {}),
          ...(network === 'httpupgrade' ? {httpupgradeSettings: {path: q.path || '/', ...(q.host ? {host: q.host} : {})}} : {}),
        },
      };
      return {
        ok: true,
        protocol,
        name: decodeURIComponent(url.hash.replace(/^#/, '')) || `${url.hostname}:${port}`,
        address: url.hostname,
        port,
        transport: network,
        security,
        sni: q.sni || undefined,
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
      const noScheme = trimmed.slice(5);
      const hashIdx = noScheme.indexOf('#');
      const name = hashIdx >= 0 ? decodeURIComponent(noScheme.slice(hashIdx + 1)) : '';
      const beforeHash = hashIdx >= 0 ? noScheme.slice(0, hashIdx) : noScheme;
      const main = beforeHash.split('?')[0];
      let method = '';
      let host = '';
      let port = 0;
      if (main.includes('@')) {
        const [userInfo, hostPort] = main.split('@');
        const decoded = userInfo.includes(':') ? decodeURIComponent(userInfo) : decodeBase64Flexible(userInfo);
        if (!decoded || !decoded.includes(':')) return {ok: false, error: 'Invalid Shadowsocks userinfo.'};
        method = decoded.split(':')[0];
        const lastColon = hostPort.lastIndexOf(':');
        host = hostPort.slice(0, lastColon);
        port = Number(hostPort.slice(lastColon + 1));
      } else {
        const decoded = decodeBase64Flexible(main);
        if (!decoded || !decoded.includes('@')) return {ok: false, error: 'Invalid legacy Shadowsocks Base64.'};
        const atIdx = decoded.lastIndexOf('@');
        const creds = decoded.slice(0, atIdx);
        const hostPort = decoded.slice(atIdx + 1);
        method = creds.split(':')[0];
        const lastColon = hostPort.lastIndexOf(':');
        host = hostPort.slice(0, lastColon);
        port = Number(hostPort.slice(lastColon + 1));
      }
      if (!host || !port) return {ok: false, error: 'Invalid Shadowsocks host:port.'};
      return {
        ok: true,
        protocol: 'Shadowsocks',
        name: name || `${host}:${port}`,
        address: host,
        port,
        transport: 'tcp',
        security: 'none',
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

  return {ok: false, error: 'Unsupported scheme. Expected vless://, vmess://, trojan://, ss://, socks://, http://, or Xray JSON.'};
}
