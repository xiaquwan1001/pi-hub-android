#!/usr/bin/env node
/**
 * 薄壳 PoC 静态门（T7）：锁住「L3 桥面只接清单能力」与安全断言不被放宽。
 * 不是 pi-hub-server/scripts/check-*.mjs（D6 冻结那组不动），是薄壳自己的仓内自检。
 *
 * 判据：
 *   S1 桥面白名单：ShellBridge.kt 的 @JavascriptInterface 方法集合必须恰好等于 L3 清单（不多不少）。
 *   S2 Keystore 不降级：SecretStore.kt 必须使用 AndroidKeyStore + AES/GCM + 256-bit + 非用户认证 + enc:v1。
 *   S3 TLS pin 不降级：MainActivity.kt 有 onReceivedSslError，只有 pin 命中分支才 proceed，其余 cancel；
 *      禁止无条件 proceed、禁止把 trust-all 写死。
 *   S4 WebView 安全设置：禁 file/content 访问、禁混合内容、禁 JS 弹窗、允许 DOM storage。
 *   S5 Manifest 安全面：allowBackup=false、权限恰为 INTERNET/ACCESS_NETWORK_STATE/WAKE_LOCK、
 *      分享入 ACTION_SEND(text/plain)、FileProvider exported=false 且 file_paths 挂上。
 *   S6 同源锁：跨源导航交外部浏览器（桥不被任意站点调用）。
 *   S7 冒烟资产在场：shell-shim.js / smoke.html / smoke.js。
 *   S8 按页防截屏（FLAG_SECURE）：桥有 setSecureScreen，MainActivity.applySecureScreen 在 `if (enabled)` 守卫下
 *      addFlags/clearFlags FLAG_SECURE（不得无条件常驻），Manifest 不得新增存储/相机/通知等无关权限。
 *   S9 附件选择 / 下载安全面：onShowFileChooser 走 ACTION_OPEN_DOCUMENT、取消必回调 onReceiveValue(null)、
 *      不发运行时权限请求；DownloadListener 走 normalizeDownloadUrl 协议白名单（仅 http/https）+
 *      DownloadManager 公共 Downloads + CookieManager Cookie 头。
 *   S10 承载面唯一性（T9 masked ui_request 收口）：薄壳只从服务器同源加载 web（`wv.loadUrl(base)`；
 *      仅 selftest 加载 assets/smoke.html），assets 恰为薄壳垫片/冒烟三件（不内嵌 web 业务副本），
 *      Kotlin+assets 零 `ui_request`/`session-ui-answer`/`masked`/`password` 明文旁路，
 *      构建不依赖旧原生 pi-hub-android（无 project 依赖、只有 :app、无旧包 import）。
 *   S11 主机地址首配（无硬编码 127 默认）：首次无保存地址必须走原生配置页（showSetup），
 *      地址经 normalizeBaseUrl 归一校验（http/https + host、禁 userinfo），不得回落 DEFAULT_BASE_URL。
 *   S12 系统栏/主题对齐（P0-5 + FIX-A）：values/values-night 分别提供 Light/Dark 主题（透明状态栏/导航栏、
 *      @color/window_bg 浅 #FFFFFF/深 #0F1115）与首配页配色；MainActivity 图标明暗/窗口底色按 Web 生效主题
 *      （显式 light/dark 覆盖系统 uiMode，auto/冷启跟随系统；桥 setWebTheme 实时重算）、
 *      onConfigurationChanged 重算，且无硬编码颜色（首配页不再恒暗）。
 *   S13 登录持久化：在 JS 桥写入或清除 Keystore 标记之前同步刷新 WebView Cookie。
 *   S14 连接失败可恢复（无无限白屏）：主框架加载超时看门狗、HTTP 4xx/5xx、TLS pin 拒绝后
 *      都必须回到原生配置页（showSetup），并可见清除旧 TLS 指纹入口；不得只 cancel 留在白屏。
 *
 * 退出码：0=全 PASS；1=有 FAIL；2=用法错。
 * `--selftest`：临时副本上跑多组坏样本（多一个桥方法 / 混合内容 ALWAYS_ALLOW / 删 cancel / allowBackup=true /
 * 删 ACTION_SEND / FLAG_SECURE 删 clearFlags / 无权守卫改成 if(true) / 文件选择取消不回调 null /
 * 下载绕过协议白名单 / 新增存储权限 / 垫片注入 ui_request 业务旁路 / 改加载本地 web 副本 /
 * 系统栏图标恒暗不跟随 uiMode / 显式 Web 主题被忽略 / 主题切换不重算 / 显式主题窗口底色仍跟系统 /
 * 窗口或首配页硬编码暗色 / TLS 拒绝后不显示配置页 / 去掉连接超时看门狗），每组必 FAIL，基线必全 PASS。
 */
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

const SELF = fileURLToPath(import.meta.url);
const DEFAULT_ROOT = path.resolve(path.dirname(SELF), "..");

const EXPECTED_BRIDGE = [
  "platformTag",
  "sdkInt",
  "languageTags",
  "systemTheme",
  "setWebTheme",
  "secretRead",
  "secretWrite",
  "tlsPins",
  "setTlsPins",
  "insets",
  "shareText",
  "shareMarkdown",
  "speak",
  "stopSpeak",
  "takePendingShare",
  "setFullscreen",
  "shareFile",
  "setSecureScreen",
];

const SRC = "app/src/main/java/dev/pi/hub/shell";
const MAIN = `${SRC}/MainActivity.kt`;
const BRIDGE = `${SRC}/ShellBridge.kt`;
const SECRET = `${SRC}/SecretStore.kt`;
const MANIFEST = "app/src/main/AndroidManifest.xml";
const RES = "app/src/main/res";
const THEMES = "app/src/main/res/values/themes.xml";
const THEMES_NIGHT = "app/src/main/res/values-night/themes.xml";
const COLORS = "app/src/main/res/values/colors.xml";
const COLORS_NIGHT = "app/src/main/res/values-night/colors.xml";
const FILE_PATHS = "app/src/main/res/xml/file_paths.xml";
const ASSETS = "app/src/main/assets";
const DOWNLOAD_POLICY = `${SRC}/DownloadPolicy.kt`;
const FILE_PICKER_POLICY = `${SRC}/FilePickerPolicy.kt`;
const BASE_URL_POLICY = `${SRC}/BaseUrlPolicy.kt`;

/** 取某函数签名起、到下一个 4 空格缩进 `}` 为止的函数体（用于把断言限定在单个函数内）。 */
function blockAfter(source, anchor) {
  const start = source.indexOf(anchor);
  if (start < 0) return null;
  const end = source.indexOf("\n    }", start);
  return end < 0 ? source.slice(start) : source.slice(start, end + 6);
}

function read(root, rel) {
  try {
    return fs.readFileSync(path.join(root, rel), "utf8");
  } catch {
    return null;
  }
}

function runChecks(root) {
  const rows = [];
  const row = (id, name, problems) => rows.push({ id, name, problems });

  const bridge = read(root, BRIDGE);
  if (bridge === null) {
    row("S1", "L3 桥面白名单", [`缺 ${BRIDGE}`]);
  } else {
    const methods = [...bridge.matchAll(/@JavascriptInterface\s+(?:public\s+)?fun\s+(\w+)/g)].map((m) => m[1]);
    const problems = [];
    const extra = methods.filter((m) => !EXPECTED_BRIDGE.includes(m));
    const missing = EXPECTED_BRIDGE.filter((m) => !methods.includes(m));
    if (extra.length) problems.push(`桥面多出非 L3 方法：${extra.join(", ")}`);
    if (missing.length) problems.push(`桥面缺少 L3 方法：${missing.join(", ")}`);
    if (new Set(methods).size !== methods.length) problems.push("桥面方法名重复");
    row("S1", "L3 桥面白名单", problems);
  }

  const secret = read(root, SECRET);
  if (secret === null) {
    row("S2", "Keystore 不降级", [`缺 ${SECRET}`]);
  } else {
    const problems = [];
    for (const needle of [
      "AndroidKeyStore",
      "AES/GCM/NoPadding",
      "setKeySize(256)",
      "setUserAuthenticationRequired(false)",
      'PREFIX = "enc:v1:"',
    ]) {
      if (!secret.includes(needle)) problems.push(`SecretStore 缺断言：${needle}`);
    }
    row("S2", "Keystore 不降级", problems);
  }

  const main = read(root, MAIN);
  if (main === null) {
    row("S3", "TLS pin 不降级", [`缺 ${MAIN}`]);
  } else {
    const problems = [];
    const proceedCount = (main.match(/handler\.proceed\(\)/g) ?? []).length;
    const cancelCount = (main.match(/handler\.cancel\(\)/g) ?? []).length;
    if (!main.includes("override fun onReceivedSslError")) problems.push("缺 onReceivedSslError 覆写");
    if (!main.includes("spkiPin(")) problems.push("缺 spkiPin 证书指纹计算");
    if (!main.includes("matchesPin(pins, certPin)")) problems.push("缺 matchesPin 指纹命中判定");
    if (proceedCount !== 1) problems.push(`handler.proceed() 必须恰 1 处（当前 ${proceedCount}）`);
    if (cancelCount < 1) problems.push("缺 handler.cancel()（fail-closed）");
    const guardIdx = main.indexOf("if (pins.isNotEmpty() && certPin != null && matchesPin(pins, certPin))");
    const proceedIdx = main.indexOf("handler.proceed()");
    const cancelIdx = main.indexOf("handler.cancel()");
    if (guardIdx < 0) problems.push("缺 pin 命中守卫条件（pins 非空 + 证书 pin + matchesPin）");
    else if (!(guardIdx < proceedIdx)) problems.push("handler.proceed() 不在 pin 命中守卫之后");
    if (cancelIdx >= 0 && guardIdx >= 0 && !(cancelIdx > proceedIdx)) problems.push("handler.cancel() 必须是守卫的 else 分支");
    row("S3", "TLS pin 不降级", problems);
  }

  if (main !== null) {
    const problems = [];
    const forbid = [
      [/setAllowFileAccess\s*\(\s*true/, "setAllowFileAccess(true)"],
      [/setAllowContentAccess\s*\(\s*true/, "setAllowContentAccess(true)"],
      [/setAllowUniversalAccessFromFileURLs\s*\(\s*true/, "setAllowUniversalAccessFromFileURLs(true)"],
      [/setAllowFileAccessFromFileURLs\s*\(\s*true/, "setAllowFileAccessFromFileURLs(true)"],
      [/setJavaScriptCanOpenWindowsAutomatically\s*\(\s*true/, "setJavaScriptCanOpenWindowsAutomatically(true)"],
      [/MIXED_CONTENT_ALWAYS_ALLOW/, "MIXED_CONTENT_ALWAYS_ALLOW"],
      [/setWebContentsDebuggingEnabled\s*\(\s*true/, "setWebContentsDebuggingEnabled(true)"],
    ];
    for (const [re, label] of forbid) if (re.test(main)) problems.push(`禁用设置命中：${label}`);
    for (const needle of [
      "allowFileAccess = false",
      "allowContentAccess = false",
      "MIXED_CONTENT_NEVER_ALLOW",
      "javaScriptCanOpenWindowsAutomatically = false",
      "domStorageEnabled = true",
      "javaScriptEnabled = true",
    ]) {
      if (!main.includes(needle)) problems.push(`缺 WebView 设置：${needle}`);
    }
    row("S4", "WebView 安全设置", problems);
  }

  const manifest = read(root, MANIFEST);
  const filePaths = read(root, FILE_PATHS);
  if (manifest === null) {
    row("S5", "Manifest 安全面", [`缺 ${MANIFEST}`]);
  } else {
    const problems = [];
    if (!manifest.includes('android:allowBackup="false"')) problems.push("allowBackup 必须为 false");
    const perms = [...manifest.matchAll(/<uses-permission\s+android:name="android\.permission\.(\w+)"/g)].map((m) => m[1]);
    const expected = ["INTERNET", "ACCESS_NETWORK_STATE", "WAKE_LOCK"];
    if (JSON.stringify([...perms].sort()) !== JSON.stringify([...expected].sort())) {
      problems.push(`权限面应恰为 ${expected.join("/")}，实际 ${perms.join("/") || "空"}`);
    }
    if (!/android\.intent\.action\.SEND/.test(manifest)) problems.push("缺外部分享入 ACTION_SEND intent-filter");
    if (!/android:mimeType="text\/plain"/.test(manifest)) problems.push("分享入需声明 text/plain");
    if (!manifest.includes("androidx.core.content.FileProvider")) problems.push("缺 FileProvider");
    if (!manifest.includes('android:exported="false"')) problems.push("FileProvider 必须 exported=false");
    if (!manifest.includes("android.support.FILE_PROVIDER_PATHS")) problems.push("缺 FILE_PROVIDER_PATHS meta-data");
    row("S5", "Manifest 安全面", problems);
  }

  if (filePaths === null) {
    row("S5b", "分享路径白名单", [`缺 ${FILE_PATHS}`]);
  } else {
    const problems = [];
    if (!/<cache-path\s+name="share"\s+path="share\/"\s*\/>/.test(filePaths)) {
      problems.push("file_paths.xml 必须有且只暴露 cache-path share/");
    }
    if (/<root-path|<external-path|<files-path/.test(filePaths)) {
      problems.push("file_paths.xml 不得暴露 root/external/files 宽路径");
    }
    row("S5b", "分享路径白名单", problems);
  }

  if (main !== null) {
    const problems = [];
    if (!main.includes("override fun shouldOverrideUrlLoading")) problems.push("缺 shouldOverrideUrlLoading 导航守卫");
    if (!main.includes("if (isSameOrigin(url)) return false")) problems.push("缺同源放行判定");
    if (!main.includes("openExternal(url)")) problems.push("跨源导航未交外部浏览器");
    if (!main.includes("originOf(url) == baseOrigin")) problems.push("同源比较未按 origin（scheme/host/port）");
    row("S6", "同源锁", problems);
  }

  {
    const problems = [];
    for (const file of ["shell-shim.js", "smoke.html", "smoke.js"]) {
      if (read(root, `${ASSETS}/${file}`) === null) problems.push(`缺冒烟/垫片资产 ${ASSETS}/${file}`);
    }
    row("S7", "冒烟资产", problems);
  }

  {
    const problems = [];
    if (bridge === null) {
      problems.push(`缺 ${BRIDGE}`);
    } else if (!/@JavascriptInterface\s+(?:public\s+)?fun\s+setSecureScreen\s*\(/.test(bridge)) {
      problems.push("ShellBridge 缺 @JavascriptInterface setSecureScreen");
    }
    if (main === null) {
      problems.push(`缺 ${MAIN}`);
    } else {
      const body = blockAfter(main, "fun applySecureScreen(enabled: Boolean)");
      if (body === null) {
        problems.push("缺 applySecureScreen(enabled: Boolean)");
      } else {
        const guardIdx = body.indexOf("if (enabled) {");
        const addIdx = body.indexOf("addFlags(WindowManager.LayoutParams.FLAG_SECURE)");
        const elseIdx = guardIdx >= 0 ? body.indexOf("} else {", guardIdx) : -1;
        const clearIdx = body.indexOf("clearFlags(WindowManager.LayoutParams.FLAG_SECURE)");
        if (guardIdx < 0) problems.push("FLAG_SECURE 缺 `if (enabled)` 按页守卫（不得无条件常驻）");
        if (addIdx < 0) problems.push("缺 addFlags(WindowManager.LayoutParams.FLAG_SECURE)");
        if (clearIdx < 0) problems.push("缺 clearFlags(WindowManager.LayoutParams.FLAG_SECURE)（离开凭据页关不掉）");
        if (guardIdx >= 0 && addIdx >= 0 && !(addIdx > guardIdx)) problems.push("addFlags 必须在 if (enabled) 守卫内");
        if (addIdx >= 0 && elseIdx >= 0 && !(elseIdx > addIdx)) problems.push("else 分支必须在 addFlags 之后");
        if (elseIdx >= 0 && clearIdx >= 0 && !(clearIdx > elseIdx)) problems.push("clearFlags 必须位于 else 分支");
      }
      const addCount = (main.match(/addFlags\(WindowManager\.LayoutParams\.FLAG_SECURE\)/g) ?? []).length;
      const clearCount = (main.match(/clearFlags\(WindowManager\.LayoutParams\.FLAG_SECURE\)/g) ?? []).length;
      if (addCount !== 1) problems.push(`addFlags(FLAG_SECURE) 必须恰 1 处（当前 ${addCount}）`);
      if (clearCount !== 1) problems.push(`clearFlags(FLAG_SECURE) 必须恰 1 处（当前 ${clearCount}）`);
    }
    if (manifest === null) {
      problems.push(`缺 ${MANIFEST}`);
    } else {
      const forbidden = manifest.match(
        /<uses-permission\s+android:name="android\.permission\.(READ_EXTERNAL_STORAGE|WRITE_EXTERNAL_STORAGE|READ_MEDIA_\w+|MANAGE_EXTERNAL_STORAGE|CAMERA|POST_NOTIFICATIONS|REQUEST_INSTALL_PACKAGES)"/g,
      );
      if (forbidden) problems.push(`Manifest 不得新增无关/运行时权限：${forbidden.join(", ")}`);
    }
    row("S8", "按页防截屏（FLAG_SECURE）", problems);
  }

  {
    const problems = [];
    if (main === null) {
      problems.push(`缺 ${MAIN}`);
    } else {
      if (!main.includes("override fun onShowFileChooser")) problems.push("缺 onShowFileChooser 覆写");
      if (!main.includes("Intent.ACTION_OPEN_DOCUMENT")) problems.push("文件选择应走 ACTION_OPEN_DOCUMENT（SAF）");
      if (!/resultCode != RESULT_OK\)[\s\S]{0,240}onReceiveValue\(null\)/.test(main)) {
        problems.push("文件选择取消分支必须回调 onReceiveValue(null)");
      }
      if (!main.includes(".onReceiveValue(null)")) problems.push("缺 filePathCallback 的 onReceiveValue(null) 兜底");
      if (/\brequestPermissions\s*\(/.test(main)) problems.push("不得请求运行时权限（文件选择走 SAF）");
      if (!main.includes("setDownloadListener")) problems.push("缺 setDownloadListener 下载监听");
      if (!main.includes("DownloadManager.Request")) problems.push("下载必须走系统 DownloadManager");
      if (!main.includes("CookieManager.getInstance().getCookie")) problems.push("下载缺 CookieManager Cookie 头（保留鉴权）");
      if (!main.includes("setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS")) {
        problems.push("下载必须落公共 Downloads 目录");
      }
      const dlBody = blockAfter(main, "private fun handleDownload(");
      if (dlBody === null) {
        problems.push("缺 handleDownload 实现");
      } else {
        if (!dlBody.includes("normalizeDownloadUrl(url)")) problems.push("下载必须经 normalizeDownloadUrl 协议白名单");
        if (!/if \(safeUrl == null\)[\s\S]{0,160}return/.test(dlBody)) problems.push("非 http/https 下载必须拒绝返回");
      }
    }
    const policy = read(root, DOWNLOAD_POLICY);
    if (policy === null) {
      problems.push(`缺 ${DOWNLOAD_POLICY}`);
    } else if (!policy.includes('scheme != "http" && scheme != "https"')) {
      problems.push("DownloadPolicy 缺 http/https 协议白名单（file/content/data/javascript 必须拒绝）");
    }
    if (read(root, FILE_PICKER_POLICY) === null) problems.push(`缺 ${FILE_PICKER_POLICY}`);
    row("S9", "附件选择 / 下载安全面", problems);
  }

  {
    // T9 收口：android 消费端 masked 密码框完全由服务器同源 web（packages/web/ui-request.js）渲染，
    // 薄壳不写业务、不存副本、不解析 ui_request；旧原生 pi-hub-android 不是 shell 的依赖。
    const problems = [];
    if (main === null) {
      problems.push(`缺 ${MAIN}`);
    } else {
      if (!main.includes("wv.loadUrl(base)")) problems.push("薄壳必须加载服务器同源 web（缺 wv.loadUrl(base)）");
      const assetLoads = [...main.matchAll(/loadUrl\(\s*"file:\/\/\/android_asset\/([^"]+)"\s*\)/g)].map((m) => m[1]);
      if (JSON.stringify(assetLoads) !== JSON.stringify(["smoke.html"])) {
        problems.push(`只允许 selftest 加载 assets/smoke.html，实际 file 加载：${assetLoads.join(",") || "无"}`);
      }
    }
    const assetsDir = path.join(root, ASSETS);
    if (fs.existsSync(assetsDir)) {
      const names = fs.readdirSync(assetsDir, { withFileTypes: true }).map((e) => e.name).sort();
      const expectedAssets = ["shell-shim.js", "smoke.html", "smoke.js"];
      if (JSON.stringify(names) !== JSON.stringify(expectedAssets)) {
        problems.push(`assets 必须恰为薄壳垫片/冒烟三件（不得内嵌 web 业务副本），实际：${names.join(",")}`);
      }
    }
    const scannable = [];
    const walk = (dir, base) => {
      if (!fs.existsSync(dir)) return;
      for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
        const full = path.join(dir, e.name);
        if (e.isDirectory()) walk(full, base);
        else if (/\.(kt|js|html)$/.test(e.name)) scannable.push({ rel: path.relative(base, full), text: fs.readFileSync(full, "utf8") });
      }
    };
    walk(path.join(root, SRC), root);
    walk(assetsDir, root);
    const bypass = /ui_request|ui-request|session-ui-answer|masked|sensitive|type\s*=\s*["']password/i;
    for (const file of scannable) {
      const m = file.text.match(bypass);
      if (m) problems.push(`${file.rel}: 薄壳侧不得出现 ui_request/密码渲染旁路（命中 ${m[0]}）`);
    }
    const settings = read(root, "settings.gradle.kts") ?? "";
    const includes = [...settings.matchAll(/include\(\s*"([^"]+)"\s*\)/g)].map((m) => m[1]);
    if (JSON.stringify(includes) !== JSON.stringify([":app"])) {
      problems.push(`settings.gradle.kts 只允许 include(":app")（不得挂旧原生工程），实际：${includes.join(",") || "无"}`);
    }
    const gradle = read(root, "app/build.gradle.kts") ?? "";
    if (/project\(\s*["'][^"']*["']\s*\)/.test(gradle)) problems.push("app/build.gradle.kts 不得依赖旧原生工程（project(...)）");
    for (const file of scannable) {
      const m = file.text.match(/^import\s+dev\.pi\.hub\.(?!shell\b)/m);
      if (m) problems.push(`${file.rel}: 不得 import 旧原生包（${m[0].trim()}）`);
    }
    row("S10", "承载面唯一性（web 渲染 ui_request / 无旧原生依赖）", problems);
  }

  {
    const problems = [];
    if (main === null) {
      problems.push(`缺 ${MAIN}`);
    } else {
      for (const needle of ["private fun startWithConfiguredBase()", "showSetup(null, saved)", "normalizeBaseUrl("]) {
        if (!main.includes(needle)) problems.push(`MainActivity 缺主机地址首配断言：${needle}`);
      }
      if (main.includes("DEFAULT_BASE_URL")) problems.push("MainActivity 不得保留硬编码默认主机地址 DEFAULT_BASE_URL");
    }
    const policy = read(root, BASE_URL_POLICY);
    if (policy === null) {
      problems.push(`缺 ${BASE_URL_POLICY}`);
    } else {
      if (!policy.includes('scheme != "http" && scheme != "https"')) {
        problems.push("BaseUrlPolicy 缺 http/https 协议白名单");
      }
      if (!policy.includes("uri.userInfo != null")) problems.push("BaseUrlPolicy 必须拒绝带 userinfo 的地址");
      if (!policy.includes("DEFAULT_HUB_PORT = 6768") || !policy.includes('scheme == "http" && uri.port == -1')) {
        problems.push("BaseUrlPolicy 必须为无端口的 http 地址补默认端口 6768（https 保持 443）");
      }
    }
    row("S11", "主机地址首配（无硬编码 127 默认）", problems);
  }

  {
    const problems = [];
    const themes = read(root, THEMES);
    const themesNight = read(root, THEMES_NIGHT);
    const colors = read(root, COLORS);
    const colorsNight = read(root, COLORS_NIGHT);
    if (themes === null) {
      problems.push(`缺 ${THEMES}`);
    } else {
      if (!themes.includes('parent="@android:style/Theme.Material.Light.NoActionBar"')) {
        problems.push("themes.xml 浅色主题需用 Theme.Material.Light.NoActionBar");
      }
      if (!themes.includes('<item name="android:windowBackground">@color/window_bg</item>')) {
        problems.push("themes.xml 窗口底需走 @color/window_bg（浅/深资源分离）");
      }
      if (!/<item name="android:statusBarColor">@android:color\/transparent<\/item>/.test(themes)) {
        problems.push("themes.xml 状态栏需透明（交给 edge-to-edge + web 安全区）");
      }
      if (!/<item name="android:navigationBarColor">@android:color\/transparent<\/item>/.test(themes)) {
        problems.push("themes.xml 导航栏需透明");
      }
      if (!themes.includes('<item name="android:windowLightStatusBar">true</item>')) {
        problems.push("themes.xml 浅色需 windowLightStatusBar=true");
      }
    }
    if (themesNight === null) {
      problems.push(`缺 ${THEMES_NIGHT}`);
    } else {
      if (!themesNight.includes('parent="@android:style/Theme.Material.NoActionBar"')) {
        problems.push("values-night/themes.xml 需用暗色 Theme.Material.NoActionBar");
      }
      if (!themesNight.includes('<item name="android:windowBackground">@color/window_bg</item>')) {
        problems.push("values-night/themes.xml 窗口底需走 @color/window_bg");
      }
      if (!/<item name="android:statusBarColor">@android:color\/transparent<\/item>/.test(themesNight)) {
        problems.push("values-night/themes.xml 状态栏需透明");
      }
      if (!themesNight.includes('<item name="android:windowLightStatusBar">false</item>')) {
        problems.push("values-night/themes.xml 需 windowLightStatusBar=false");
      }
    }
    if (colors === null || !colors.includes('<color name="window_bg">#FFFFFF</color>')) {
      problems.push("values/colors.xml 缺浅色 window_bg=#FFFFFF");
    }
    if (colorsNight === null || !colorsNight.includes('<color name="window_bg">#0F1115</color>')) {
      problems.push("values-night/colors.xml 缺深色 window_bg=#0F1115");
    }
    if (colors === null || !colors.includes('<color name="window_bg_light">#FFFFFF</color>') ||
      !colors.includes('<color name="window_bg_dark">#0F1115</color>')) {
      problems.push("values/colors.xml 缺显式主题固定底色 window_bg_light=#FFFFFF / window_bg_dark=#0F1115");
    }
    if (!main?.includes("ThemeMode.kt") && read(root, `${SRC}/ThemeMode.kt`) === null) {
      problems.push(`缺 ${SRC}/ThemeMode.kt（Web 主题→夜间态纯函数）`);
    }
    if (main === null) {
      problems.push(`缺 ${MAIN}`);
    } else {
      if (!main.includes("private fun applySystemBars()")) problems.push("MainActivity 缺 applySystemBars()");
      if (!main.includes("isAppearanceLightStatusBars = !night")) {
        problems.push("状态栏图标明暗必须跟随系统 uiMode（isAppearanceLightStatusBars = !night）");
      }
      if (!main.includes("isAppearanceLightNavigationBars = !night")) {
        problems.push("导航栏图标明暗必须跟随系统 uiMode（isAppearanceLightNavigationBars = !night）");
      }
      if (!main.includes("override fun onConfigurationChanged(newConfig: Configuration)")) {
        problems.push("缺 onConfigurationChanged（uiMode 变化时重算系统栏/配色）");
      }
      if (!main.includes("window.dispatchEvent(new Event('pihub:system-theme'))")) {
        problems.push("onConfigurationChanged 须通知 web 重取系统主题（pihub:system-theme）");
      }
      if (bridge === null || !bridge.includes("fun systemTheme()")) {
        problems.push("ShellBridge 缺 systemTheme（薄壳内 auto 主题跟随系统 uiMode）");
      }
      if (bridge === null || !/fun\s+setWebTheme\s*\(\s*mode\s*:\s*String\s*\)/.test(bridge)) {
        problems.push("ShellBridge 缺 setWebTheme(mode)（Web 显式主题同步到系统栏/窗口底色）");
      }
      if (!main.includes("resolveNightMode(webTheme, isNightMode())")) {
        problems.push("系统栏/窗口底色须按 Web 生效主题解析（resolveNightMode(webTheme, isNightMode())）");
      }
      if (!/fun\s+setWebTheme\s*\(\s*mode\s*:\s*String\s*\)/.test(main)) {
        problems.push("MainActivity 缺 setWebTheme(mode) 同步入口");
      } else {
        const webThemeBody = blockAfter(main, "internal fun setWebTheme(mode: String)");
        if (webThemeBody === null || !webThemeBody.includes("normalizeWebTheme(mode)") || !webThemeBody.includes("applySystemBars()")) {
          problems.push("setWebTheme 须归一 Web 主题并立即 applySystemBars() 重算");
        }
      }
      const barsBody = blockAfter(main, "private fun applySystemBars()");
      if (barsBody === null || !barsBody.includes("R.color.window_bg_dark") || !barsBody.includes("R.color.window_bg_light")) {
        problems.push("applySystemBars 窗口/WebView 底色须按生效主题取 window_bg_light/window_bg_dark（显式主题不跟系统资源）");
      }
      if (!main.includes("window.statusBarColor = Color.TRANSPARENT")) problems.push("缺运行时透明状态栏");
      if (!main.includes("window.navigationBarColor = Color.TRANSPARENT")) problems.push("缺运行时透明导航栏");
      if (/Color\.parseColor\("#/.test(main)) problems.push("MainActivity 不得硬编码颜色（改用 values/values-night 资源）");
      const setupBody = blockAfter(main, "private fun showSetup(");
      if (setupBody === null) {
        problems.push("缺 showSetup 实现");
      } else if (!setupBody.includes("applySetupTheme(")) {
        problems.push("showSetup 必须按主题资源应用配色（applySetupTheme）");
      }
      const setupThemeBody = blockAfter(main, "private fun applySetupTheme(");
      if (setupThemeBody === null) {
        problems.push("缺 applySetupTheme 实现");
      } else {
        for (const needle of [
          "R.color.window_bg",
          "R.color.setup_title",
          "R.color.setup_secondary",
          "R.color.setup_text",
          "R.color.setup_hint",
          "R.color.setup_danger",
          "R.color.setup_primary",
        ]) {
          if (!setupThemeBody.includes(needle)) problems.push(`首配页配色缺资源 ${needle}`);
        }
      }
    }
    row("S12", "系统栏/主题对齐（Light/Dark 资源 + 图标明暗）", problems);
  }

  {
    const problems = [];
    const write = blockAfter(bridge ?? "", "fun secretWrite(") ?? "";
    const flushAt = write.indexOf("CookieManager.getInstance().flush()");
    if (flushAt < 0 || write.indexOf("activity.secretStore.write(key, value)") < flushAt) {
      problems.push("secretWrite 须先同步刷新 Cookie，再写入或删除标记");
    }
    if (write.includes("runOnUiThread") || write.includes("getCookie(")) {
      problems.push("刷新不得转发给 UI 线程或读取 Cookie 值");
    }
    row("S13", "登录与登出的 WebView Cookie 持久化", problems);
  }

  {
    const problems = [];
    if (main === null) {
      problems.push(`缺 ${MAIN}`);
    } else {
      for (const needle of [
        "override fun onReceivedHttpError",
        "LOAD_TIMEOUT_MS",
        "mainHandler.postDelayed(watchdog, LOAD_TIMEOUT_MS)",
        "private fun cancelLoadWatchdog()",
      ]) {
        if (!main.includes(needle)) problems.push(`连接恢复缺断言：${needle}`);
      }
      const sslBody = blockAfter(main, "override fun onReceivedSslError");
      if (sslBody === null || !sslBody.includes("showSetup(")) {
        problems.push("onReceivedSslError 拒绝分支须 showSetup 回配置页（不能只 cancel 留白屏）");
      }
      if (sslBody === null || !sslBody.includes("clearPinsHost")) {
        problems.push("TLS 拒绝回配置页时须提供清除旧指纹入口");
      }
      const httpBody = blockAfter(main, "override fun onReceivedHttpError");
      if (httpBody === null || !httpBody.includes("isForMainFrame") || !httpBody.includes("showSetup(")) {
        problems.push("onReceivedHttpError 主框架 4xx/5xx 须 showSetup 回配置页");
      }
      const loadBody = blockAfter(main, "private fun loadBase(");
      if (loadBody === null || !loadBody.includes("postDelayed(watchdog") || !loadBody.includes("showSetup(")) {
        problems.push("loadBase 须有超时看门狗并在超时后 showSetup 回配置页");
      }
      const setupBody = blockAfter(main, "private fun showSetup(");
      if (setupBody === null || !setupBody.includes("cancelLoadWatchdog()")) {
        problems.push("showSetup 须取消加载看门狗");
      }
      if (setupBody !== null && !setupBody.includes("清除该主机 TLS 指纹")) {
        problems.push("配置页须有清除 TLS 指纹按钮文案");
      }
    }
    row("S14", "连接失败可恢复（超时/HTTP/TLS 不无限白屏）", problems);
  }

  return rows;
}

function report(rows) {
  let fails = 0;
  for (const r of rows) {
    if (r.problems.length === 0) {
      console.log(`PASS ${r.id} ${r.name}`);
    } else {
      fails += 1;
      console.log(`FAIL ${r.id} ${r.name}`);
      for (const p of r.problems) console.log(`     - ${p}`);
    }
  }
  console.log(`[shell-check] ${fails === 0 ? "PASS" : "FAIL"}（${rows.length - fails}/${rows.length} 项）`);
  return fails;
}

function copyProject(srcRoot, dstRoot) {
  for (const rel of [SRC, MANIFEST, RES, ASSETS, "settings.gradle.kts", "app/build.gradle.kts"]) {
    const from = path.join(srcRoot, rel);
    if (!fs.existsSync(from)) continue;
    const to = path.join(dstRoot, rel);
    fs.mkdirSync(path.dirname(to), { recursive: true });
    fs.cpSync(from, to, { recursive: true });
  }
}

function mutate(file, fn) {
  const text = fs.readFileSync(file, "utf8");
  fs.writeFileSync(file, fn(text));
}

function selftest() {
  const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "pi-hub-shell-check-"));
  try {
    const base = path.join(tmp, "base");
    copyProject(DEFAULT_ROOT, base);
    const baseline = report(runChecks(base));
    let bad = baseline === 0 ? 0 : 1;

    const cases = [
      {
        name: "多一个桥方法",
        rel: BRIDGE,
        fn: (s) => s.replace("class ShellBridge", 'class ShellBridge_extra {}\nclass ShellBridge') + "\nclass Extra { @JavascriptInterface fun copyClipboard() {} }\n",
      },
      {
        name: "只写 Keystore 标记，遗漏 Cookie 刷盘",
        rel: BRIDGE,
        fn: (s) => s.replace("CookieManager.getInstance().flush()", "/* removed */"),
      },
      { name: "混合内容 ALWAYS_ALLOW", rel: MAIN, fn: (s) => s.replace("MIXED_CONTENT_NEVER_ALLOW", "MIXED_CONTENT_ALWAYS_ALLOW") },
      { name: "删 cancel（fail-open）", rel: MAIN, fn: (s) => s.replace("handler.cancel()", "/* removed */") },
      {
        name: "allowBackup=true",
        rel: MANIFEST,
        fn: (s) => s.replace('android:allowBackup="false"', 'android:allowBackup="true"'),
      },
      {
        name: "删 ACTION_SEND 分享入",
        rel: MANIFEST,
        fn: (s) => s.replace(/<!-- L3 外部分享入[\s\S]*?<\/intent-filter>/, ""),
      },
      {
        name: "FLAG_SECURE 删 clearFlags（关不掉防截屏）",
        rel: MAIN,
        fn: (s) => s.replace("window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)", "/* removed */"),
      },
      {
        name: "FLAG_SECURE 无守卫改 if(true)（常驻防截屏）",
        rel: MAIN,
        fn: (s) =>
          s.replace(
            "fun applySecureScreen(enabled: Boolean) {\n        if (enabled) {",
            "fun applySecureScreen(enabled: Boolean) {\n        if (true) {",
          ),
      },
      {
        name: "文件选择取消不回调 null",
        rel: MAIN,
        fn: (s) => s.split("callback.onReceiveValue(null)").join("/* removed */"),
      },
      {
        name: "下载绕过协议白名单",
        rel: MAIN,
        fn: (s) => s.replace("normalizeDownloadUrl(url)", "url"),
      },
      {
        name: "Manifest 新增存储权限",
        rel: MANIFEST,
        fn: (s) =>
          s.replace(
            "<application",
            '<uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE" />\n\n    <application',
          ),
      },
      {
        name: "垫片注入 ui_request 密码旁路",
        rel: `${ASSETS}/shell-shim.js`,
        fn: (s) => s.replace("window.PiHubShell = shell;", "window.PiHubShell = shell;\n// session-ui-answer bypass"),
      },
      {
        name: "改加载本地 web 副本（不再承载服务器 web）",
        rel: MAIN,
        fn: (s) => s.replace('wv.loadUrl(base)', 'wv.loadUrl("file:///android_asset/index.html")'),
      },
      {
        name: "恢复硬编码 127 默认地址（跳过首配页）",
        rel: MAIN,
        fn: (s) => s.replace("showSetup(null, saved)", 'loadBase("http://127.0.0.1:6768")'),
      },
      {
        name: "系统栏图标恒暗（不跟随 uiMode）",
        rel: MAIN,
        fn: (s) => s.replace("isAppearanceLightStatusBars = !night", "isAppearanceLightStatusBars = false"),
      },
      {
        name: "WebView 底色硬编码暗色（浅色首帧闪黑）",
        rel: MAIN,
        fn: (s) => s.replace("wv.setBackgroundColor(getColor(R.color.window_bg))", 'wv.setBackgroundColor(Color.parseColor("#0f1115"))'),
      },
      {
        name: "首配页恢复硬编码暗色底",
        rel: MAIN,
        fn: (s) => s.replace("v.root.setBackgroundColor(getColor(R.color.window_bg))", 'v.root.setBackgroundColor(Color.parseColor("#0f1115"))'),
      },
      {
        name: "显式 Web 主题被忽略（系统栏只看 uiMode）",
        rel: MAIN,
        fn: (s) => s.replace("resolveNightMode(webTheme, isNightMode())", "isNightMode()"),
      },
      {
        name: "Web 主题切换不立即重算系统栏",
        rel: MAIN,
        fn: (s) => s.replace("            webTheme = normalized\n            applySystemBars()", "            webTheme = normalized"),
      },
      {
        name: "显式主题下窗口底色仍跟系统资源",
        rel: MAIN,
        fn: (s) => s.replace("getColor(if (night) R.color.window_bg_dark else R.color.window_bg_light)", "getColor(R.color.window_bg)"),
      },
      {
        name: "TLS 拒绝后只 cancel 不回配置页",
        rel: MAIN,
        fn: (s) => s.replace("                    cancelLoadWatchdog()\n                    runOnUiThread {\n                        val current = prefs.getString(PREFS_KEY_BASE_URL, \"\").orEmpty().ifEmpty { url }\n                        showSetup(\n                            \"TLS 证书校验失败（主机 ${host.ifEmpty { \"?\" }}，已保存指纹 ${pins.size} 条）。\" +\n                                \"请检查地址/证书，必要时清除旧指纹后重试。\",\n                            current,\n                            clearPinsHost = host.takeIf { pins.isNotEmpty() },\n                        )\n                    }", ""),
      },
      {
        name: "去掉连接超时看门狗",
        rel: MAIN,
        fn: (s) => s.replace("            mainHandler.postDelayed(watchdog, LOAD_TIMEOUT_MS)\n", ""),
      },
      {
        name: "去掉 http 默认端口 6768（旧端可连、薄壳超时）",
        rel: BASE_URL_POLICY,
        fn: (s) => s.replace('if (scheme == "http" && uri.port == -1)', "if (false)"),
      },
    ];
    for (const c of cases) {
      const dir = path.join(tmp, `case-${cases.indexOf(c)}`);
      copyProject(DEFAULT_ROOT, dir);
      mutate(path.join(dir, c.rel), c.fn);
      const fails = runChecks(dir).reduce((n, r) => n + (r.problems.length ? 1 : 0), 0);
      if (fails > 0) console.log(`SELFTEST OK 坏样本必红：${c.name}`);
      else {
        console.log(`SELFTEST FAIL 坏样本仍绿：${c.name}`);
        bad = 1;
      }
    }
    console.log(`[shell-check] SELFTEST ${bad === 0 ? "OK" : "FAIL"}`);
    process.exit(bad);
  } finally {
    fs.rmSync(tmp, { recursive: true, force: true });
  }
}

const argv = process.argv.slice(2);
if (argv.includes("--selftest")) {
  selftest();
} else {
  const fails = report(runChecks(DEFAULT_ROOT));
  process.exit(fails === 0 ? 0 : 1);
}
