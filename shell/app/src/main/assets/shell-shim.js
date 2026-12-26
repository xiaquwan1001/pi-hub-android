// 薄壳注入的极薄 JS 垫片：只把 PiHubNative（L3 桥）包装成语义入口，不含业务逻辑。
// web 可通过 window.PiHubShell 订阅返回键/外部分享入/安全区；未接入时不影响原 web 行为。
(function () {
  "use strict";
  if (window.PiHubShell) return;

  // T14/D18：薄壳内启用移动端仿原生排版（html.pihub-shell 作用域，浏览器直连不受影响）。
  try {
    document.documentElement.classList.add("pihub-shell");
  } catch (e) {}

  const pendingShares = [];
  const shell = {
    // 页面可覆盖：返回 "handled" 表示已消费返回键；否则壳按 WebView 历史退回/退出。
    onBack: null,
    // 页面可覆盖：外部分享入回调（{text, subject}）。
    onShareIncoming: null,
    // 页面可覆盖：TTS 播完回调（壳 evaluateJavascript 调 _onSpeakDone）。
    onSpeakDone: null,
    _applyInsets: function (top, bottom, left, right) {
      // Android WindowInsets 是物理像素；CSS 自定义属性必须是 CSS px（= 物理 px / devicePixelRatio），
      // 否则 --safe-top 会按物理像素放大（vivo 1440x3168 dpr~3.5 下 197px 变 ~690px 物理高度，
      // 顶部出现一大块空白并把内容夹挤到下方）。bridge insets() 仍返回原始 px 供设备取证。
      const dpr = window.devicePixelRatio || 1;
      top = Math.round(top / dpr);
      bottom = Math.round(bottom / dpr);
      left = Math.round(left / dpr);
      right = Math.round(right / dpr);
      let el = document.getElementById("pihub-shell-insets");
      if (!el) {
        el = document.createElement("style");
        el.id = "pihub-shell-insets";
        document.head.appendChild(el);
      }
      el.textContent =
        ":root{--safe-top:" + top + "px !important;--safe-bottom:" + bottom + "px !important;" +
        "--pihub-inset-top:" + top + "px;--pihub-inset-bottom:" + bottom + "px;" +
        "--pihub-inset-left:" + left + "px;--pihub-inset-right:" + right + "px;}";
    },
    _onSpeakDone: function () {
      if (typeof shell.onSpeakDone === "function") shell.onSpeakDone();
      try {
        window.dispatchEvent(new CustomEvent("pihub:speak-done"));
      } catch (e) {}
    },
    _receiveShare: function (payload) {
      let parsed = payload;
      try {
        if (typeof payload === "string") parsed = JSON.parse(payload);
      } catch (e) {
        return;
      }
      if (typeof shell.onShareIncoming === "function") shell.onShareIncoming(parsed);
      else pendingShares.push(parsed);
    },
    takePendingShare: function () {
      if (pendingShares.length) return pendingShares.shift();
      try {
        const raw = window.PiHubNative && window.PiHubNative.takePendingShare();
        return raw ? JSON.parse(raw) : null;
      } catch (e) {
        return null;
      }
    },
    // 文件/PNG 分享（L3-4）：filename 消毒、mime 白名单、base64 大小上限均由壳侧判定，非法返回 false。
    shareFile: function (filename, mime, base64Data) {
      try {
        return !!(window.PiHubNative && window.PiHubNative.shareFile(String(filename || ""), String(mime || ""), String(base64Data || "")));
      } catch (e) {
        return false;
      }
    },
    // 按页防截屏开关（L3-7）：令牌/登录/设置页进入时 true，离开时 false（默认不全局开）。
    setSecureScreen: function (enabled) {
      try {
        if (window.PiHubNative && window.PiHubNative.setSecureScreen) {
          window.PiHubNative.setSecureScreen(!!enabled);
          return true;
        }
      } catch (e) {}
      return false;
    },
  };
  window.PiHubShell = shell;
  window.dispatchEvent(new CustomEvent("pihub:shell-ready"));
})();
