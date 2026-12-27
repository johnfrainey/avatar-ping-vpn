/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 */

import {useEffect, useMemo, useState} from 'react';
import {
  Check,
  Copy,
  Download,
  FileCode2,
  FolderOpen,
  Search,
  ShieldCheck,
  Terminal,
} from 'lucide-react';
import {inspectConfigUri, type ParsedConfigPreview} from './utils/configParser';

type SectionTab = 'overview' | 'explorer' | 'parser' | 'cicd';

interface AndroidFileMeta {
  path: string;
  name: string;
  module: string;
  size: number;
  ext: string;
  isBinary: boolean;
}

interface AndroidManifestResponse {
  files: AndroidFileMeta[];
  modules: string[];
  totalFiles: number;
  totalBytes: number;
}

const SAMPLE_VLESS =
  'vless://11111111-2222-3333-4444-555555555555@de.example.com:443?encryption=none&flow=xtls-rprx-vision&security=reality&sni=www.cloudflare.com&fp=chrome&pbk=PUBLIC_KEY_SAMPLE&sid=ab12&type=tcp#Germany%20Reality';

const MODULES_SUMMARY = [
  {name: ':app', stack: 'Kotlin · Hilt · Navigation Compose', role: 'Entry point, AndroidManifest, VpnService.prepare consent flow, adaptive launcher icons, Persian/English resources'},
  {name: ':core', stack: 'Kotlin · Coroutines · Serialization', role: 'Domain models, traffic/duration formatters, country flag inference, LogRedactor secret stripper'},
  {name: ':domain', stack: 'Kotlin', role: 'Clean Architecture repository contracts for servers, subscriptions, settings, logs, and traffic'},
  {name: ':config', stack: 'Kotlin · JUnit', role: 'VLESS, VMess, Trojan, Shadowsocks, SOCKS, HTTP, and Xray JSON parser, validator, and XrayJsonBuilder'},
  {name: ':subscription', stack: 'Kotlin · OkHttp · JUnit', role: 'Base64, plain-text, and JSON subscription parser with Subscription-Userinfo header support'},
  {name: ':data', stack: 'Room · DataStore · Android Keystore', role: 'AES-256-GCM Keystore-encrypted server and subscription storage, transactional updates, log trimming'},
  {name: ':xray', stack: 'gomobile · XTLS/Xray-core', role: 'XrayEngine interface and XrayBridgeAdapter calling compiled official Go Xray-core bindings'},
  {name: ':vpn', stack: 'Android VpnService · NDK JNI', role: 'AvatarPingVpnService, hev-socks5-tunnel JNI bridge, VpnStateMachine, NetworkChangeMonitor, BootReceiver'},
  {name: ':ui', stack: 'Jetpack Compose · Material 3 · CameraX', role: 'RTL/LTR dark navy theme and all 10 native screens including QR scanner and live throughput dashboard'},
];

const PIPELINE_STEPS = [
  {step: '01', title: 'Checkout & Toolchain', detail: 'Installs JDK 17, Go 1.23.4, Android SDK 35, and NDK 27.2.12479018 on ubuntu-latest.'},
  {step: '02', title: 'Compile Official Xray-core', detail: 'Runs scripts/build-xray-aar.sh using gomobile bind targeting arm64-v8a, armeabi-v7a, and x86_64.'},
  {step: '03', title: 'Compile hev-socks5-tunnel', detail: 'Clones heiher/hev-socks5-tunnel recursively and compiles libhev-socks5-tunnel.so via ndk-build.'},
  {step: '04', title: 'Verify Native ABIs', detail: 'Runs scripts/verify-native-libs.sh to fail fast if any ABI binary is missing or undersized.'},
  {step: '05', title: 'Unit Tests & Debug APK', detail: 'Executes gradle testDebugUnitTest across modules and builds AvatarPing-debug-apk artifact.'},
  {step: '06', title: 'Optional Signed Release APK', detail: 'Builds and uploads AvatarPing-release-apk when GitHub keystore secrets are present.'},
];

function formatBytes(bytes: number): string {
  if (bytes >= 1024 * 1024) return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
  if (bytes >= 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${bytes} B`;
}

export default function App() {
  const [activeTab, setActiveTab] = useState<SectionTab>('overview');
  const [manifest, setManifest] = useState<AndroidManifestResponse | null>(null);
  const [manifestError, setManifestError] = useState<string | null>(null);
  const [selectedModule, setSelectedModule] = useState<string>('all');
  const [fileQuery, setFileQuery] = useState<string>('');
  const [selectedFile, setSelectedFile] = useState<AndroidFileMeta | null>(null);
  const [fileContent, setFileContent] = useState<string>('');
  const [fileLoading, setFileLoading] = useState<boolean>(false);
  const [copiedKey, setCopiedKey] = useState<string | null>(null);
  const [logoError, setLogoError] = useState<boolean>(false);

  const [rawConfig, setRawConfig] = useState<string>(SAMPLE_VLESS);
  const [parsedPreview, setParsedPreview] = useState<ParsedConfigPreview>(() => inspectConfigUri(SAMPLE_VLESS));

  useEffect(() => {
    fetch('/api/android-files')
      .then((res) => {
        if (!res.ok) throw new Error('Unable to load Android repository manifest.');
        return res.json() as Promise<AndroidManifestResponse>;
      })
      .then((data) => {
        setManifest(data);
        const preferred =
          data.files.find((f) => f.path === 'native/xray-bridge/libxraybridge.go') ||
          data.files.find((f) => !f.isBinary);
        if (preferred) {
          setSelectedFile(preferred);
        }
      })
      .catch((err) => setManifestError((err as Error).message));
  }, []);

  useEffect(() => {
    if (!selectedFile || selectedFile.isBinary) {
      setFileContent('');
      return;
    }
    setFileLoading(true);
    fetch(`/api/android-file?path=${encodeURIComponent(selectedFile.path)}`)
      .then((res) => res.json())
      .then((data: {content?: string; error?: string}) => {
        setFileContent(data.content ?? data.error ?? '');
      })
      .catch(() => setFileContent('Failed to load file contents.'))
      .finally(() => setFileLoading(false));
  }, [selectedFile]);

  const filteredFiles = useMemo(() => {
    if (!manifest) return [];
    const q = fileQuery.trim().toLowerCase();
    return manifest.files.filter((file) => {
      const moduleMatch = selectedModule === 'all' || file.module === selectedModule;
      const queryMatch = !q || file.path.toLowerCase().includes(q);
      return moduleMatch && queryMatch;
    });
  }, [manifest, selectedModule, fileQuery]);

  const handleCopy = (key: string, value: string) => {
    navigator.clipboard?.writeText(value).then(() => {
      setCopiedKey(key);
      window.setTimeout(() => setCopiedKey(null), 1600);
    });
  };

  const handleDownload = () => {
    window.location.href = '/api/download-android-project';
  };

  const handleInspect = (value: string) => {
    setRawConfig(value);
    setParsedPreview(inspectConfigUri(value));
  };

  return (
    <div className="min-h-screen bg-[#070B14] text-slate-100">
      <header className="sticky top-0 z-20 border-b border-slate-800/80 bg-[#070B14]/95 backdrop-blur">
        <div className="mx-auto flex max-w-6xl items-center justify-between gap-8 px-6 py-4">
          <button
            type="button"
            onClick={() => setActiveTab('overview')}
            className="text-lg font-bold tracking-tight text-slate-100 whitespace-nowrap shrink-0 cursor-pointer"
          >
            AvatarPing
          </button>

          <nav className="hidden md:flex items-center gap-6 text-sm font-medium text-slate-400">
            {(
              [
                ['overview', 'Overview'],
                ['explorer', 'Explorer'],
                ['parser', 'Parser Lab'],
                ['cicd', 'CI/CD'],
              ] as const
            ).map(([id, label]) => (
              <button
                key={id}
                type="button"
                onClick={() => setActiveTab(id)}
                className={`whitespace-nowrap shrink-0 cursor-pointer border-b pb-0.5 transition-colors ${
                  activeTab === id
                    ? 'border-sky-400 text-slate-100'
                    : 'border-transparent hover:text-slate-200'
                }`}
              >
                {label}
              </button>
            ))}
          </nav>

          <div className="flex items-center gap-3 shrink-0">
            <button
              type="button"
              onClick={handleDownload}
              className="inline-flex items-center gap-2 rounded-lg bg-sky-500 px-4 py-2 text-xs font-semibold text-slate-950 transition-colors hover:bg-sky-400 whitespace-nowrap shrink-0 cursor-pointer"
            >
              <Download className="h-3.5 w-3.5" />
              Download Project
            </button>
          </div>
        </div>

        <div className="flex md:hidden items-center gap-4 overflow-x-auto border-t border-slate-800/70 px-6 py-2.5 text-sm">
          {(
            [
              ['overview', 'Overview'],
              ['explorer', 'Explorer'],
              ['parser', 'Parser Lab'],
              ['cicd', 'CI/CD'],
            ] as const
          ).map(([id, label]) => (
            <button
              key={id}
              type="button"
              onClick={() => setActiveTab(id)}
              className={`whitespace-nowrap shrink-0 cursor-pointer ${
                activeTab === id ? 'text-sky-400 font-semibold' : 'text-slate-400'
              }`}
            >
              {label}
            </button>
          ))}
        </div>
      </header>

      <main className="mx-auto max-w-6xl px-6 py-10">
        {activeTab === 'overview' && (
          <div className="space-y-12">
            <section className="grid gap-10 lg:grid-cols-[1.35fr_0.65fr] items-stretch">
              <div className="flex flex-col justify-center space-y-5">
                <p className="text-xs font-medium text-sky-400 tracking-wide">
                  com.avatarping.vpn · Native Android · Kotlin & Jetpack Compose
                </p>
                <h1 className="text-4xl font-bold tracking-tight text-slate-100 leading-tight text-balance">
                  Native Xray-core VPN client built for Android VpnService and GitHub Actions.
                </h1>
                <p className="max-w-2xl text-base text-slate-300 leading-relaxed">
                  This web interface is a repository studio for inspecting and downloading the generated native Android project located in <code className="text-sky-300">/android</code>. It never simulates a VPN connection in the browser. Compile the genuine APK via GitHub Actions, where official Xray-core (<code className="text-sky-300">libxraybridge.aar</code>) and <code className="text-sky-300">hev-socks5-tunnel</code> are built from upstream source.
                </p>
                <div className="flex flex-wrap items-center gap-4 pt-2">
                  <button
                    type="button"
                    onClick={handleDownload}
                    className="inline-flex items-center gap-2 rounded-lg bg-sky-500 px-5 py-2.5 text-sm font-semibold text-slate-950 transition-colors hover:bg-sky-400 whitespace-nowrap shrink-0 cursor-pointer"
                  >
                    <Download className="h-4 w-4" />
                    Download avatarping-android-project.zip
                  </button>
                  <button
                    type="button"
                    onClick={() => setActiveTab('explorer')}
                    className="inline-flex items-center gap-2 rounded-lg border border-slate-700 px-5 py-2.5 text-sm font-medium text-slate-200 transition-colors hover:border-slate-500 whitespace-nowrap shrink-0 cursor-pointer"
                  >
                    <FolderOpen className="h-4 w-4" />
                    Browse Source Files
                  </button>
                </div>
              </div>

              <div className="flex items-center justify-center rounded-2xl border border-slate-800 bg-[#0F172A] p-8">
                {!logoError ? (
                  <img
                    src="/assets/aistudio/5859546439837486100_99_255eca6c.jpg"
                    alt="AvatarPing application icon"
                    referrerPolicy="no-referrer"
                    onError={() => setLogoError(true)}
                    className="h-56 w-56 rounded-full object-cover"
                  />
                ) : (
                  <div className="flex h-56 w-56 flex-col items-center justify-center rounded-full bg-slate-800 text-slate-200">
                    <ShieldCheck className="h-12 w-12 text-sky-400" />
                    <span className="mt-2 font-semibold">AvatarPing</span>
                  </div>
                )}
              </div>
            </section>

            <section className="grid grid-cols-2 gap-4 lg:grid-cols-4 border-y border-slate-800/90 py-6">
              <div>
                <p className="text-xs text-slate-400">Generated Files</p>
                <p className="mt-1 text-2xl font-semibold text-slate-100 tabular-nums">
                  {manifest ? manifest.totalFiles : '—'}
                </p>
                <p className="text-xs text-slate-500 tabular-nums">
                  {manifest ? formatBytes(manifest.totalBytes) : 'Scanning /android'}
                </p>
              </div>
              <div>
                <p className="text-xs text-slate-400">Target Android SDK</p>
                <p className="mt-1 text-2xl font-semibold text-slate-100 tabular-nums">API 24–35</p>
                <p className="text-xs text-slate-500">Android 7.0 through Android 15</p>
              </div>
              <div>
                <p className="text-xs text-slate-400">Native ABIs</p>
                <p className="mt-1 text-2xl font-semibold text-slate-100">3 Targets</p>
                <p className="text-xs text-slate-500">arm64-v8a · armeabi-v7a · x86_64</p>
              </div>
              <div>
                <p className="text-xs text-slate-400">Default Locale</p>
                <p className="mt-1 text-2xl font-semibold text-slate-100">Persian RTL</p>
                <p className="text-xs text-slate-500">English LTR secondary</p>
              </div>
            </section>

            <section className="space-y-4">
              <div>
                <h2 className="text-2xl font-semibold text-slate-100">Real Packet Routing Architecture</h2>
                <p className="mt-1 text-sm text-slate-400">
                  Every outbound socket opened by Xray-core invokes Android <code className="text-sky-300">VpnService.protect(fd)</code> before dialing to eliminate routing loops.
                </p>
              </div>
              <div className="grid gap-4 md:grid-cols-4">
                {[
                  {index: '01', title: 'Android VpnService', body: 'Establishes tun0 (198.18.0.1/30), DNS routing, optional IPv6, and per-app allow/disallow rules.'},
                  {index: '02', title: 'hev-socks5-tunnel', body: 'Compiled via Android NDK into libhev-socks5-tunnel.so; forwards TUN packets to 127.0.0.1:10808.'},
                  {index: '03', title: 'Xray-core Go Bridge', body: 'Official github.com/xtls/xray-core compiled via gomobile bind with stats and core.Dial probing.'},
                  {index: '04', title: 'Honest Verification', body: 'State transitions to Connected only after measureActiveDelay completes a real HTTPS probe.'},
                ].map((item) => (
                  <div key={item.index} className="rounded-xl border border-slate-800 bg-[#0F172A] p-5">
                    <p className="text-xs font-mono text-sky-400">{item.index}</p>
                    <h3 className="mt-2 text-base font-semibold text-slate-100">{item.title}</h3>
                    <p className="mt-1.5 text-sm text-slate-400 leading-relaxed">{item.body}</p>
                  </div>
                ))}
              </div>
            </section>

            <section className="space-y-4">
              <div>
                <h2 className="text-2xl font-semibold text-slate-100">Clean Architecture Modules</h2>
                <p className="mt-1 text-sm text-slate-400">
                  Nine Gradle modules separating Xray engine lifecycle, parsing, encrypted storage, and Compose screens.
                </p>
              </div>
              <div className="overflow-x-auto rounded-xl border border-slate-800 bg-[#0F172A]">
                <table className="w-full text-left text-sm">
                  <thead className="border-b border-slate-800 text-xs text-slate-400">
                    <tr>
                      <th className="px-4 py-3 font-medium">Module</th>
                      <th className="px-4 py-3 font-medium">Stack</th>
                      <th className="px-4 py-3 font-medium">Responsibility</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-800/70">
                    {MODULES_SUMMARY.map((mod) => (
                      <tr key={mod.name} className="hover:bg-slate-800/40">
                        <td className="px-4 py-3 font-mono text-sky-300 whitespace-nowrap">{mod.name}</td>
                        <td className="px-4 py-3 text-slate-300 whitespace-nowrap">{mod.stack}</td>
                        <td className="px-4 py-3 text-slate-400">{mod.role}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </section>
          </div>
        )}

        {activeTab === 'explorer' && (
          <div className="grid gap-6 lg:grid-cols-[320px_1fr] items-start">
            <aside className="rounded-xl border border-slate-800 bg-[#0F172A] p-4 space-y-3">
              <div className="relative">
                <Search className="absolute left-3 top-2.5 h-4 w-4 text-slate-500" />
                <input
                  type="text"
                  value={fileQuery}
                  onChange={(e) => setFileQuery(e.target.value)}
                  placeholder="Filter file path..."
                  className="w-full rounded-lg border border-slate-700 bg-[#070B14] py-2 pl-9 pr-3 text-sm text-slate-100 placeholder:text-slate-500 focus:border-sky-400 focus:outline-none"
                />
              </div>

              <div className="flex flex-wrap gap-1.5">
                {['all', ...(manifest?.modules ?? [])].map((mod) => (
                  <button
                    key={mod}
                    type="button"
                    onClick={() => setSelectedModule(mod)}
                    className={`rounded-md px-2.5 py-1 text-xs font-medium transition-colors cursor-pointer whitespace-nowrap shrink-0 ${
                      selectedModule === mod
                        ? 'bg-sky-500/20 text-sky-300'
                        : 'text-slate-400 hover:bg-slate-800 hover:text-slate-200'
                    }`}
                  >
                    {mod}
                  </button>
                ))}
              </div>

              {manifestError && (
                <p className="text-xs text-rose-400">{manifestError}</p>
              )}

              <div className="max-h-[580px] overflow-y-auto divide-y divide-slate-800/60">
                {filteredFiles.map((file) => {
                  const isActive = selectedFile?.path === file.path;
                  return (
                    <button
                      key={file.path}
                      type="button"
                      onClick={() => setSelectedFile(file)}
                      className={`flex w-full items-center justify-between gap-2 px-2 py-2 text-left text-xs transition-colors cursor-pointer ${
                        isActive ? 'bg-sky-500/15 text-sky-200' : 'text-slate-300 hover:bg-slate-800/50'
                      }`}
                    >
                      <span className="truncate font-mono">{file.path}</span>
                      <span className="shrink-0 text-slate-500 tabular-nums">{formatBytes(file.size)}</span>
                    </button>
                  );
                })}
              </div>
            </aside>

            <section className="rounded-xl border border-slate-800 bg-[#0F172A] overflow-hidden">
              <div className="flex items-center justify-between gap-4 border-b border-slate-800 px-5 py-3.5">
                <div className="flex items-center gap-2 min-w-0">
                  <FileCode2 className="h-4 w-4 shrink-0 text-sky-400" />
                  <span className="truncate font-mono text-sm text-slate-200">
                    {selectedFile ? selectedFile.path : 'Select a file'}
                  </span>
                </div>
                {selectedFile && !selectedFile.isBinary && (
                  <button
                    type="button"
                    onClick={() => handleCopy('file', fileContent)}
                    className="inline-flex items-center gap-1.5 rounded-md border border-slate-700 px-3 py-1.5 text-xs font-medium text-slate-200 hover:border-slate-500 whitespace-nowrap shrink-0 cursor-pointer"
                  >
                    {copiedKey === 'file' ? <Check className="h-3.5 w-3.5 text-emerald-400" /> : <Copy className="h-3.5 w-3.5" />}
                    {copiedKey === 'file' ? 'Copied' : 'Copy'}
                  </button>
                )}
              </div>

              {selectedFile?.isBinary ? (
                <div className="p-8 text-sm text-slate-400">
                  Binary asset ({formatBytes(selectedFile.size)}). Included directly inside the downloadable Android project archive.
                </div>
              ) : (
                <pre className="max-h-[640px] overflow-auto bg-[#070B14] p-5 text-xs leading-relaxed text-slate-200 font-mono">
                  {fileLoading ? 'Loading file...' : fileContent || 'Select a source file from the list to inspect it.'}
                </pre>
              )}
            </section>
          </div>
        )}

        {activeTab === 'parser' && (
          <div className="space-y-6">
            <div>
              <h2 className="text-2xl font-semibold text-slate-100">Configuration Parser Inspector</h2>
              <p className="mt-1 text-sm text-slate-400">
                Mirrors the validation and Xray outbound schema mapping in <code className="text-sky-300">config/src/main/kotlin/com/avatarping/config/ConfigParser.kt</code>. Credentials are redacted in preview output.
              </p>
            </div>

            <div className="grid gap-6 lg:grid-cols-2 items-start">
              <div className="rounded-xl border border-slate-800 bg-[#0F172A] p-5 space-y-4">
                <label htmlFor="uri-input" className="block text-sm font-medium text-slate-200">
                  Share link or Xray JSON
                </label>
                <textarea
                  id="uri-input"
                  value={rawConfig}
                  onChange={(e) => handleInspect(e.target.value)}
                  rows={8}
                  className="w-full rounded-lg border border-slate-700 bg-[#070B14] p-3 font-mono text-xs text-slate-100 focus:border-sky-400 focus:outline-none"
                />
                <div className="flex flex-wrap gap-2 text-xs">
                  <button
                    type="button"
                    onClick={() => handleInspect(SAMPLE_VLESS)}
                    className="rounded-md border border-slate-700 px-3 py-1.5 text-slate-300 hover:border-slate-500 cursor-pointer"
                  >
                    Load VLESS REALITY
                  </button>
                  <button
                    type="button"
                    onClick={() =>
                      handleInspect('trojan://examplepass@nl.example.com:8443?type=grpc&security=tls&sni=nl.example.com&serviceName=grpcSvc#Netherlands')
                    }
                    className="rounded-md border border-slate-700 px-3 py-1.5 text-slate-300 hover:border-slate-500 cursor-pointer"
                  >
                    Load Trojan gRPC
                  </button>
                  <button
                    type="button"
                    onClick={() =>
                      handleInspect('ss://YWVzLTI1Ni1nY206c2VjcmV0@fi.example.com:8388#Finland')
                    }
                    className="rounded-md border border-slate-700 px-3 py-1.5 text-slate-300 hover:border-slate-500 cursor-pointer"
                  >
                    Load Shadowsocks
                  </button>
                </div>
              </div>

              <div className="rounded-xl border border-slate-800 bg-[#0F172A] p-5 space-y-4">
                {parsedPreview.ok ? (
                  <>
                    <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-slate-400">
                      <span className="text-emerald-400 font-medium">Valid</span>
                      <span aria-hidden="true">·</span>
                      <span>{parsedPreview.protocol}</span>
                      <span aria-hidden="true">·</span>
                      <span>{parsedPreview.transport}</span>
                      <span aria-hidden="true">·</span>
                      <span>{parsedPreview.security}</span>
                    </div>
                    <div className="grid grid-cols-2 gap-3 text-sm">
                      <div>
                        <p className="text-xs text-slate-500">Remarks</p>
                        <p className="text-slate-100">{parsedPreview.name}</p>
                      </div>
                      <div>
                        <p className="text-xs text-slate-500">Endpoint</p>
                        <p className="font-mono text-slate-100 tabular-nums">
                          {parsedPreview.address}:{parsedPreview.port}
                        </p>
                      </div>
                    </div>
                    {parsedPreview.warnings && parsedPreview.warnings.length > 0 && (
                      <div className="rounded-lg border border-amber-500/30 bg-amber-500/10 p-3 text-xs text-amber-200">
                        {parsedPreview.warnings.join(' ')}
                      </div>
                    )}
                    <pre className="max-h-72 overflow-auto rounded-lg bg-[#070B14] p-4 font-mono text-xs text-sky-100">
                      {parsedPreview.xrayOutboundJson}
                    </pre>
                  </>
                ) : (
                  <div className="rounded-lg border border-rose-500/30 bg-rose-500/10 p-4 text-sm text-rose-200">
                    {parsedPreview.error}
                  </div>
                )}
              </div>
            </div>
          </div>
        )}

        {activeTab === 'cicd' && (
          <div className="space-y-8">
            <div>
              <h2 className="text-2xl font-semibold text-slate-100">GitHub Actions APK Build Pipeline</h2>
              <p className="mt-1 text-sm text-slate-400">
                Workflow path: <code className="text-sky-300">.github/workflows/android-build.yml</code>. Because this browser workspace lacks JDK, Go, and Android NDK, real APK compilation happens inside GitHub Actions or your local Android Studio toolchain.
              </p>
            </div>

            <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
              {PIPELINE_STEPS.map((item) => (
                <div key={item.step} className="rounded-xl border border-slate-800 bg-[#0F172A] p-5">
                  <p className="font-mono text-xs text-sky-400">{item.step}</p>
                  <h3 className="mt-2 text-base font-semibold text-slate-100">{item.title}</h3>
                  <p className="mt-1.5 text-sm text-slate-400 leading-relaxed">{item.detail}</p>
                </div>
              ))}
            </div>

            <div className="rounded-xl border border-slate-800 bg-[#0F172A] p-6 space-y-4">
              <div className="flex items-center justify-between">
                <div className="flex items-center gap-2 text-sm font-medium text-slate-200">
                  <Terminal className="h-4 w-4 text-sky-400" />
                  Push extracted archive to GitHub
                </div>
                <button
                  type="button"
                  onClick={() =>
                    handleCopy(
                      'git',
                      `unzip avatarping-android-project.zip -d avatarping\ncd avatarping\ngit init -b main\ngit add .\ngit commit -m "Initial AvatarPing native Android Xray-core client"\ngit remote add origin https://github.com/<your-user>/avatarping.git\ngit push -u origin main`
                    )
                  }
                  className="inline-flex items-center gap-1.5 rounded-md border border-slate-700 px-3 py-1.5 text-xs text-slate-200 hover:border-slate-500 cursor-pointer"
                >
                  {copiedKey === 'git' ? <Check className="h-3.5 w-3.5 text-emerald-400" /> : <Copy className="h-3.5 w-3.5" />}
                  {copiedKey === 'git' ? 'Copied' : 'Copy Commands'}
                </button>
              </div>
              <pre className="overflow-x-auto rounded-lg bg-[#070B14] p-4 font-mono text-xs text-slate-200 leading-relaxed">{`unzip avatarping-android-project.zip -d avatarping
cd avatarping
git init -b main
git add .
git commit -m "Initial AvatarPing native Android Xray-core client"
git remote add origin https://github.com/<your-user>/avatarping.git
git push -u origin main`}</pre>
            </div>

            <div className="rounded-xl border border-slate-800 bg-[#0F172A] p-6 space-y-3">
              <h3 className="text-base font-semibold text-slate-100">Optional Release Signing Secrets</h3>
              <p className="text-sm text-slate-400">
                Never commit keystores or passwords. Add these four repository secrets under GitHub Settings → Secrets and variables → Actions to emit a signed release APK:
              </p>
              <div className="grid gap-2 font-mono text-xs text-sky-300 sm:grid-cols-2">
                <div>ANDROID_KEYSTORE_BASE64</div>
                <div>ANDROID_KEYSTORE_PASSWORD</div>
                <div>ANDROID_KEY_ALIAS</div>
                <div>ANDROID_KEY_PASSWORD</div>
              </div>
            </div>
          </div>
        )}
      </main>

      <footer className="border-t border-slate-800/80 py-6 mt-8">
        <div className="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-4 px-6 text-xs text-slate-500">
          <span>AvatarPing · Fast. Secure. Connected.</span>
          <span>Apache-2.0 · Xray-core (MPL-2.0) · hev-socks5-tunnel (MIT)</span>
        </div>
      </footer>
    </div>
  );
}
