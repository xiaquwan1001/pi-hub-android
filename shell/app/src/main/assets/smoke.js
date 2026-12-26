// 薄壳 PoC 真机冒烟页：只调用 L3 桥，不依赖 hub；结果写 document.title（WebChromeClient 落 logcat）+ console。
// 自动项只做「不弹面板」的桥调用与安全拒绝断言；shareFile 成功、文件选择、下载、FLAG_SECURE 截图取证交给页面按钮人工触发。
(function () {
  "use strict";

  // 1x1 透明 PNG（合法最小图片），供人工点「分享 PNG」触发 shareFile 成功路径。
  const SMOKE_PNG_BASE64 =
    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==";

  function run() {
    const N = window.PiHubNative;
    const out = [];
    const check = (name, ok, detail) => out.push(name + ":" + (ok ? "PASS" : "FAIL") + (detail ? "(" + detail + ")" : ""));
    try {
      const tag = N.platformTag();
      check("platformTag", /^android \d/.test(tag), tag);
      const sdk = N.sdkInt();
      check("sdkInt", sdk >= 26, String(sdk));
      const langs = N.languageTags();
      check("languageTags", typeof langs === "string" && langs.length > 0, langs);

      N.secretWrite("smoke", "hello-keystore");
      check("secretRoundtrip", N.secretRead("smoke") === "hello-keystore");
      N.secretWrite("smoke", "");
      check("secretDelete", N.secretRead("smoke") === "");

      const colon = "00:01:02:03:04:05:06:07:08:09:0A:0B:0C:0D:0E:0F:" +
        "10:11:12:13:14:15:16:17:18:19:1A:1B:1C:1D:1E:1F";
      const expectedPin = "sha256/AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=";
      N.setTlsPins("smoke.example", colon);
      check("tlsPinNormalize", N.tlsPins("smoke.example") === expectedPin, N.tlsPins("smoke.example"));
      N.setTlsPins("smoke.example", "");
      check("tlsPinClear", N.tlsPins("smoke.example") === "");

      const insets = JSON.parse(N.insets() || "{}");
      check("insets", typeof insets.top === "number" && typeof insets.bottom === "number", JSON.stringify(insets));

      // FLAG_SECURE 按页开关：先开再关（真机取证看 logcat `secure_screen=true/false`；截图拦截用手动按钮保持开启）。
      const secureOk = typeof N.setSecureScreen === "function";
      if (secureOk) {
        N.setSecureScreen(true);
        N.setSecureScreen(false);
      }
      check("setSecureScreen", secureOk);

      // shareFile 安全失败口径（不落盘、不弹面板，必须返回 false）
      const badMime = N.shareFile("x.txt", "application/x-evil", "aGk=");
      const badJsMime = N.shareFile("x.txt", "text/javascript", "aGk=");
      const badBase64 = N.shareFile("x.txt", "text/plain", "!!!not-base64!!!");
      const emptyData = N.shareFile("", "text/plain", "");
      check("shareFileReject", badMime === false && badJsMime === false && badBase64 === false && emptyData === false);

      window.PiHubShell.onBack = function () {
        document.title = "SMOKE_BACK_HANDLED";
        return "handled";
      };
      window.PiHubShell.onShareIncoming = function (payload) {
        document.title = "SMOKE_SHARE:" + (payload && payload.text ? payload.text : "");
      };
    } catch (e) {
      out.push("ERR:" + String(e));
    }
    const line = "SMOKE:" + out.join("|");
    document.getElementById("out").textContent = line;
    document.title = line;
    console.log("SMOKE_RESULT " + out.join("|"));
  }

  function bindActions() {
    const N = window.PiHubNative;
    const outEl = document.getElementById("action-out");
    const say = (msg) => {
      if (outEl) outEl.textContent += msg + "\n";
      console.log("SMOKE_ACTION " + msg);
    };
    const on = (id, handler) => {
      const el = document.getElementById(id);
      if (el) el.addEventListener("click", handler);
    };

    on("btn-share-png", function () {
      try {
        const ok = N.shareFile("smoke-card.png", "image/png", SMOKE_PNG_BASE64);
        say("shareFile(smoke-card.png,image/png)=" + ok);
      } catch (e) {
        say("shareFile err=" + String(e));
      }
    });

    on("btn-share-traversal", function () {
      try {
        const ok = N.shareFile("../../evil.txt", "text/plain", "aGVsbG8=");
        say("shareFile(../../evil.txt,text/plain)=" + ok + " (壳侧应消毒为 evil.txt)");
      } catch (e) {
        say("shareFile err=" + String(e));
      }
    });

    on("btn-pick", function () {
      const input = document.getElementById("file-input");
      const accept = document.getElementById("pick-accept");
      if (!input) return;
      if (accept && accept.value.trim()) input.accept = accept.value.trim();
      say("file chooser: accept=" + input.accept + " multiple=" + input.multiple);
      input.value = "";
      input.click();
    });

    const secureState = document.getElementById("secure-state");
    let secureOn = false;
    on("btn-secure", function () {
      secureOn = !secureOn;
      try {
        N.setSecureScreen(secureOn);
        if (secureState) secureState.textContent = secureOn ? "on（此状态下截图应被系统拦截/黑屏）" : "off";
        say("setSecureScreen(" + secureOn + ")");
      } catch (e) {
        say("setSecureScreen err=" + String(e));
      }
    });

    const fileInput = document.getElementById("file-input");
    if (fileInput) {
      fileInput.addEventListener("change", function () {
        const names = Array.prototype.map.call(fileInput.files || [], (f) => f.name + "(" + f.size + "B)");
        say("file chooser picked=" + (names.length ? names.join(",") : "(none/取消)" ));
      });
    }

    on("btn-download", function () {
      const input = document.getElementById("dl-url");
      const url = input ? input.value.trim() : "";
      if (!url) return;
      say("download: " + url);
      const a = document.createElement("a");
      a.href = url;
      a.download = "";
      document.body.appendChild(a);
      a.click();
      a.remove();
    });
  }

  function init() {
    if (window.PiHubNative && window.PiHubShell) {
      run();
      bindActions();
    }
  }

  if (window.PiHubShell) init();
  else window.addEventListener("pihub:shell-ready", init, { once: true });
})();
