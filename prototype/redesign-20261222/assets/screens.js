/* ============================================================
   MediTag 三版重设计原型 · 画板数据 + 渲染/缩放/导航
   所有界面结构三版共用，视觉差异完全由主题 CSS 变量驱动
   ============================================================ */
(function () {
  "use strict";

  /* ---------- 线性图标库（内联 SVG，无外部依赖） ---------- */
  var P = {
    settings: '<path d="M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.25a2 2 0 0 1-2 0l-.15-.08a2 2 0 0 0-2.73.73l-.22.38a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74l-.15.09a2 2 0 0 0-.73 2.73l.22.38a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.25a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.22-.39a2 2 0 0 0-.73-2.73l-.15-.08a2 2 0 0 1-1-1.74v-.5a2 2 0 0 1 1-1.74l.15-.09a2 2 0 0 0 .73-2.73l-.22-.38a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.25a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2z"/><circle cx="12" cy="12" r="3"/>',
    camera: '<path d="M4 8h3l2-3h6l2 3h3a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1z"/><circle cx="12" cy="13.5" r="3.4"/>',
    capsule: '<path d="m10.5 20.5 10-10a4.95 4.95 0 1 0-7-7l-10 10a4.95 4.95 0 1 0 7 7Z"/><path d="m8.5 8.5 7 7"/>',
    contactless: '<path d="M6 8.3a7.5 7.5 0 0 1 0 7.4"/><path d="M9.5 6.2a11.7 11.7 0 0 1 0 11.6"/><path d="M12.9 4.1a15.9 15.9 0 0 1 0 15.8"/><path d="M16.4 2a20.2 20.2 0 0 1 0 20"/>',
    list: '<path d="M8 6h13M8 12h13M8 18h13"/><circle cx="3.4" cy="6" r="1.4" fill="currentColor" stroke="none"/><circle cx="3.4" cy="12" r="1.4" fill="currentColor" stroke="none"/><circle cx="3.4" cy="18" r="1.4" fill="currentColor" stroke="none"/>',
    mic: '<rect x="9" y="3" width="6" height="11" rx="3"/><path d="M5.5 11a6.5 6.5 0 0 0 13 0"/><path d="M12 17.5V21"/>',
    back: '<path d="M15 5l-7 7 7 7"/>',
    arrowRight: '<path d="M9 5l7 7-7 7"/>',
    check: '<path d="M5 12.5l4.5 4.5L19 7.5"/>',
    checkCircle: '<circle cx="12" cy="12" r="9"/><path d="M8 12.3l2.7 2.7L16.5 9"/>',
    x: '<path d="M6 6l12 12M18 6L6 18"/>',
    info: '<circle cx="12" cy="12" r="9"/><path d="M12 11v5"/><path d="M12 7.7h.01" stroke-width="2.8"/>',
    alert: '<path d="M12 3.5 22 20H2L12 3.5z"/><path d="M12 10v4.4"/><path d="M12 17.3h.01" stroke-width="2.8"/>',
    calendar: '<rect x="3.5" y="5" width="17" height="16" rx="3"/><path d="M3.5 9.5h17M8 3v4M16 3v4"/>',
    refresh: '<path d="M20 11a8 8 0 0 0-14-5.3L4 8"/><path d="M4 4v4h4"/><path d="M4 13a8 8 0 0 0 14 5.3L20 16"/><path d="M20 20v-4h-4"/>',
    edit: '<path d="M4 20h4L19.5 8.5a2.12 2.12 0 0 0-3-3L5 17v3z"/><path d="M13.5 6.5l3 3"/>',
    trash: '<path d="M4 7h16M9 7V5a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v2M6.5 7l1 13h9l1-13"/><path d="M10 11v6M14 11v6"/>',
    tag: '<path d="M3.5 12V4.5A1 1 0 0 1 4.5 3.5H12l8.5 8.5a1.5 1.5 0 0 1 0 2.1l-6.4 6.4a1.5 1.5 0 0 1-2.1 0L3.5 12z"/><circle cx="8.2" cy="8.2" r="1.4"/>',
    flash: '<path d="M13 2 4 14h6l-1 8 9-12h-6l1-8z"/>',
    image: '<rect x="3.5" y="4.5" width="17" height="15" rx="3"/><circle cx="8.5" cy="9.5" r="1.6"/><path d="m4 17 5-4 4 3 3-2 4 3"/>',
    keyboard: '<rect x="2.5" y="6" width="19" height="12" rx="2.5"/><path d="M6 10h.01M10 10h.01M14 10h.01M18 10h.01M6 14h.01M18 14h.01M9 14h6" stroke-width="2.2"/>',
    search: '<circle cx="11" cy="11" r="7"/><path d="m20 20-3.8-3.8"/>',
    volume: '<path d="M4 9.5v5h3.5L13 19V5L7.5 9.5H4z"/><path d="M16 9a4 4 0 0 1 0 6M18.5 6.5a7.5 7.5 0 0 1 0 11"/>',
    plus: '<path d="M12 5v14M5 12h14"/>',
    minus: '<path d="M5 12h14"/>',
    box: '<path d="M21 8 12 3 3 8v8l9 5 9-5V8z"/><path d="M3 8l9 5 9-5M12 13v8"/>',
    clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3.5 2"/>',
    signal: '<path d="M4 20v-3M9 20v-7M14 20V9M19 20V5" stroke-width="2.4"/>',
    wifi: '<path d="M2.5 9.5a14 14 0 0 1 19 0M5.5 13a9.5 9.5 0 0 1 13 0M8.6 16.4a5 5 0 0 1 6.8 0"/><path d="M12 19.6h.01" stroke-width="2.6"/>',
    battery: '<rect x="2.5" y="8" width="18" height="9" rx="2.5"/><path d="M22.5 11v3" stroke-width="2"/><rect x="4.5" y="10" width="12" height="5" rx="1" fill="currentColor" stroke="none"/>',
    send: '<path d="M22 2 11 13M22 2l-7 20-4-9-9-4 20-7z"/>',
    scan: '<path d="M4 8V6a2 2 0 0 1 2-2h2M16 4h2a2 2 0 0 1 2 2v2M20 16v2a2 2 0 0 1-2 2h-2M8 20H6a2 2 0 0 1-2-2v-2"/><path d="M4 12h16"/>',
    sparkles: '<path d="M12 4l1.8 4.7L18.5 10.5l-4.7 1.8L12 17l-1.8-4.7L5.5 10.5l4.7-1.8L12 4z"/><path d="M19 15l.7 1.8 1.8.7-1.8.7L19 20l-.7-1.8-1.8-.7 1.8-.7L19 15z"/>',
    home: '<path d="M4 11 12 4l8 7"/><path d="M6 10v9a1 1 0 0 0 1 1h10a1 1 0 0 0 1-1v-9"/>',
    shield: '<path d="M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6l8-3z"/><path d="M9 12l2 2 4-4"/>',
    edit2: '<path d="M12 20h9"/><path d="M16.5 3.5a2.12 2.12 0 0 1 3 3L7 19l-4 1 1-4 12.5-12.5z"/>'
  };

  function ic(name, cls) {
    // 始终保证 ic 基类存在（尺寸/颜色/flex 约束都挂在基类上），兼容 "ic ic-16" 这类传参
    var classes = (cls || "ic").split(/\s+/);
    var out = [];
    for (var i = 0; i < classes.length; i++) {
      if (classes[i] && out.indexOf(classes[i]) === -1) out.push(classes[i]);
    }
    if (out.indexOf("ic") === -1) out.unshift("ic");
    return '<svg class="' + out.join(" ") + '" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' + (P[name] || "") + "</svg>";
  }

  function SB(cam) {
    return '<div class="statusbar' + (cam ? " is-on-cam" : "") + '"><span>9:41</span><span class="sb-right">' +
      ic("signal", "ic ic-16") + ic("wifi", "ic ic-16") + ic("battery", "ic ic-16") + "</span></div>";
  }

  function PKG(o) {
    o = o || {};
    return '<div class="pkg ' + (o.small ? "is-small " : "") + (o.cls || "") + '"' + (o.style ? ' style="' + o.style + '"' : "") + ">" +
      '<div class="pkg-band"></div>' +
      '<div class="pkg-name">' + (o.name || "阿托伐他汀钙片") + "</div>" +
      '<div class="pkg-spec">' + (o.spec || "20mg × 28片") + "</div>" +
      '<div class="pkg-line" style="top:57%;width:64%"></div>' +
      '<div class="pkg-line" style="top:65%;width:46%"></div>' +
      '<div class="pkg-barcode"></div>' +
      '<div class="pkg-exp">' + (o.exp || "效期 2027-03") + "</div></div>";
  }

  function CAM(o) {
    o = o || {};
    var inner = o.scan
      ? '<div class="cam-scan-card"><div class="csc-label">药品包装条码 · 背面</div><div class="csc-code">6 901234 567890</div><div class="csc-barcode"></div><div class="csc-row"><span>EAN-13 商品条码</span><span>有效期 2027-03</span></div></div>'
      : PKG({ cls: "cam-pkg" });
    return '<div class="cam" style="' + (o.full ? "" : "top:34px;left:9px;right:9px;bottom:7px;border-radius:23px;") + '">' +
      '<div class="cam-scene"><div class="cam-table"></div>' + inner + '<div class="cam-vignette"></div></div>' +
      (o.children || "") + "</div>";
  }

  var BALL = '<div class="assistant-ball">' + ic("mic", "ic ic-32") + "</div>";
  var BACK = function (label) {
    return '<button class="btn-back">' + ic("back") + "<span>" + (label || "主页") + "</span></button>";
  };

  var SCREENS = [];

  /* ---------------- 01 首页 ---------------- */
  SCREENS.push({
    id: "home", short: "首页", title: "01 · 首页「安心药盒」", src: "HomeScreen.kt · Screen.HOME",
    tag: "主页面 / 路由 HOME", tagCls: "",
    html:
      SB() +
      '<div class="page-body" style="gap:13px;padding-top:2px">' +
        '<div class="topbar" style="padding:4px 4px 0">' +
          '<div class="tb-titles"><div class="tb-title">安心药盒</div>' +
          '<div class="tb-sub">家庭药品管理 · 碰一下就知道</div></div>' +
          '<button class="icon-btn" title="AI 设置">' + ic("settings", "ic-25") + "</button>" +
        "</div>" +
        '<div style="display:grid;grid-template-columns:repeat(3,1fr);gap:15px;flex:1;min-height:0">' +
          homeCard("badge", "capsule", "录入药品", "拍药盒，AI 帮您填好药名和有效期", "开始录入", "var(--primary)") +
          homeCard("badge badge-recog", "contactless", "识别药品", "药盒碰一下，马上知道是什么药、能不能吃", "碰一碰识别", "var(--recognize)") +
          homeCard("badge badge-ok", "list", "我的药箱", "过期 1 · 快到期 2", "查看药箱", "var(--ok)") +
        "</div>" +
        '<div class="banner">' + ic("info") + "<span>先录入并贴好 NFC 标签，以后碰一碰就能查</span></div>" +
      "</div>" + BALL
  });

  function homeCard(badgeCls, glyph, title, sub, action, color) {
    return '<div class="card" style="display:flex;flex-direction:column;padding:17px 19px 15px;gap:8px">' +
      '<div class="m-row g12"><div class="' + badgeCls + '">' + ic(glyph, "ic-28") + "</div>" +
      '<div style="flex:1;min-width:0"><div style="font-size:25px;font-weight:900;line-height:1.16;color:var(--text)">' + title + "</div>" +
      '<div class="m-sub" style="margin-top:4px;font-size:13.5px;line-height:1.38;min-height:37px">' + sub + "</div></div></div>" +
      '<div style="flex:1"></div>' +
      '<div class="m-spread"><span style="font-size:17px;font-weight:800;color:' + color + '">' + action + "</span>" +
      '<span style="width:40px;height:40px;border-radius:50%;display:grid;place-items:center;background:color-mix(in srgb,' + color + " 13%, transparent);color:" + color + '">' + ic("arrowRight", "ic-20") + "</span></div></div>";
  }

  /* ---------------- 02 录入药品（相机 + 悬浮双栏） ---------------- */
  SCREENS.push({
    id: "entry", short: "录入药品", title: "02 · 录入药品（全屏相机 + 悬浮卡）", src: "EntryScreen.kt · Screen.ENTRY",
    tag: "主页面 / 路由 ENTRY", tagCls: "",
    html:
      CAM() +
      '<div class="app-page" style="pointer-events:none">' +
        SB() +
        '<div class="page-body" style="gap:10px;padding-top:2px;pointer-events:auto">' +
          '<div class="topbar" style="padding:2px 2px 0;gap:10px">' +
            BACK("主页") +
            '<span class="cam-title-pill" style="height:44px;font-size:21px">录入药品</span>' +
          "</div>" +
          '<div style="display:grid;grid-template-columns:0.82fr 1.18fr;gap:12px;flex:1;min-height:0">' +
            /* 左：AI 识别卡 */
            '<section class="float-card m-col" style="gap:9px;padding:14px 16px">' +
              '<div class="m-row g10"><div class="badge is-48">' + ic("camera", "ic-24") + "</div>" +
              '<div class="m-h3" style="font-size:20px">AI 识别</div></div>' +
              '<div class="m-sub" style="font-size:12.8px;line-height:1.45">语音引导转动药盒录一段视频，自动识别药名和有效期</div>' +
              '<button class="btn btn-primary btn-block" style="height:46px">' + ic("camera") + "开始录像识别</button>" +
              '<div class="m-row g8"><button class="btn btn-ghost" style="flex:1;height:42px;font-size:14.5px">扫码</button>' +
              '<button class="btn btn-ghost" style="flex:1;height:42px;font-size:14.5px">' + ic("image", "ic-18") + "相册</button></div>" +
              '<div class="banner banner-ok banner-compact">' + ic("checkCircle", "ic-18") + "<span>已识别：阿托伐他汀钙片 · 有效期 2027-03</span></div>" +
            "</section>" +
            /* 右：药品表单卡 */
            '<section class="float-card m-col" style="padding:6px 16px 14px;gap:0">' +
              '<div class="field"><span class="f-label">药品名称</span><div class="f-input">阿托伐他汀钙片</div></div>' +
              '<div class="divider"></div>' +
              '<div class="field"><span class="f-label">生产日期</span><div class="f-input m-num">2025-03' + ic("calendar") + "</div></div>" +
              '<div class="divider"></div>' +
              '<div class="field"><span class="f-label">有效期至</span><div class="f-input m-num">2027-03' + ic("calendar") + "</div></div>" +
              '<div style="flex:1;min-height:8px"></div>' +
              '<button class="btn btn-primary btn-block" style="height:50px;font-size:17px">' + ic("check") + "确认入库</button>" +
            "</section>" +
          "</div>" +
        "</div>" +
        BALL +
      "</div>"
  });

  /* ---------------- 03 视频采集引导 ---------------- */
  SCREENS.push({
    id: "capture", short: "视频采集", title: "03 · 360° 视频引导采集", src: "CaptureGuidanceOverlay.kt · VideoPhase 状态机",
    tag: "全屏覆盖层 / 采集态", tagCls: "is-overlay",
    html:
      SB() +
      CAM({
        children:
          /* 顶部：返回 + 标题 + 阶段 */
          '<div class="cam-topbar" style="top:10px">' +
            '<button class="btn btn-white" style="height:44px;padding:0 16px;font-size:15.5px">' + ic("back", "ic-20") + "主页</button>" +
            '<span class="cam-title-pill" style="height:42px;font-size:19px">录入药品</span>' +
            '<span class="cam-pill" style="margin-left:2px">' + ic("clock", "ic-17") + "正面 · 停 3 秒</span>" +
            '<span style="flex:1"></span>' +
            '<button class="icon-btn is-dark-glass" style="width:44px;height:44px">' + ic("flash", "ic-22") + "</button>" +
          "</div>" +
          /* 识别状态 chips */
          '<div class="m-row g8" style="position:absolute;top:62px;left:14px;right:14px;z-index:4">' +
            '<span class="cam-pill"><span class="spinner"></span>识别中</span>' +
            '<span class="cam-pill is-good">' + ic("checkCircle", "ic-16") + "药名</span>" +
            '<span class="cam-pill">' + ic("clock", "ic-16") + "效期</span>" +
          "</div>" +
          /* ROI 取景框 */
          '<div class="roi" style="left:25%;top:25%;width:50%;height:46%">' +
            '<span class="corner-b"></span><span class="corner-b2"></span></div>' +
          /* 底部操作 */
          '<div class="cam-bottombar" style="bottom:10px;gap:10px">' +
            '<button class="btn btn-primary" style="height:48px;padding:0 22px">提前完成</button>' +
            '<button class="btn btn-white" style="height:48px;padding:0 22px">' + ic("volume", "ic-20") + "重听</button>" +
            '<button class="btn btn-white" style="height:48px;padding:0 22px">' + ic("refresh", "ic-20") + "重录</button>" +
            '<span style="flex:1"></span>' +
            '<span class="cam-pill" style="height:42px;font-size:15px;padding:0 18px">请把药盒正面正对取景框，保持稳定</span>' +
          "</div>"
      })
  });

  /* ---------------- 04 识别结果核对面板 ---------------- */
  SCREENS.push({
    id: "result", short: "结果核对", title: "04 · 识别结果核对（关键帧 + 说明书双 Tab）", src: "RecognitionResultPanel.kt",
    tag: "全屏面板 / 识别完成", tagCls: "is-overlay",
    html:
      CAM() +
      '<div class="scrim"></div>' +
      '<section class="sheet sheet-full">' +
        '<div class="sheet-head">' +
          '<div class="sheet-title">识别结果</div>' +
          '<button class="btn btn-ghost btn-sm" style="height:40px">' + ic("edit", "ic-16") + "修改信息</button>" +
          '<button class="icon-btn" style="width:40px;height:40px;box-shadow:none">' + ic("x", "ic-20") + "</button>" +
        "</div>" +
        '<div class="two-pane" style="grid-template-columns:1.08fr 1fr">' +
          /* 左：标注横幅 + 关键信息 */
          '<div class="pane scroll" style="gap:9px;padding-right:2px">' +
            '<div class="banner banner-ok">' + ic("checkCircle") +
              "<span>AI 已根据这段视频的 6 个关键帧标注，关键信息已加粗，请核对</span></div>" +
            '<div class="card" style="padding:13px 16px 15px">' +
              '<div class="m-h3" style="font-size:17px;margin-bottom:9px"><span class="title-accent"></span>识别关键信息</div>' +
              keyInfoRow("药品名称", "阿托伐他汀钙片", "第 2 帧 · 正面 · 2.0 秒", true) +
              keyInfoRow("生产日期", "2025-03", "第 5 帧 · 喷码特写 · 8.4 秒", false) +
              keyInfoRow("有效期至", "2027-03", "第 5 帧 · 喷码特写 · 8.4 秒", true) +
              keyInfoRow("追溯码", "8100 0012 3456 7890 1234", "第 6 帧 · 条码 · 10.1 秒", false) +
              '<div class="banner banner-warn banner-compact" style="margin-top:9px">' + ic("alert", "ic-18") +
                "<span>这次信息把握不大，请一定核对药盒说明书</span></div>" +
            "</div>" +
          "</div>" +
          /* 右：Tab + 关键帧 */
          '<div class="pane" style="gap:9px">' +
            '<div class="tab-row"><button class="tab-btn is-on">识别依据</button><button class="tab-btn">药品说明</button></div>' +
            '<div class="m-caption" style="font-size:12.5px;font-weight:700;color:var(--text-2)">视频关键帧（AI 识别依据）· 被引用帧高亮</div>' +
            '<div style="display:grid;grid-template-columns:repeat(3,1fr);grid-auto-rows:1fr;gap:9px;flex:1;min-height:0">' +
              frameThumb("第 1 帧 · 正面", false, "0.0s") +
              frameThumb("第 2 帧 · 药名", true, "2.0s") +
              frameThumb("第 3 帧 · 侧面", false, "4.1s") +
              frameThumb("第 4 帧 · 背面", false, "6.3s") +
              frameThumb("第 5 帧 · 效期", true, "8.4s") +
              frameThumb("第 6 帧 · 条码", true, "10.1s") +
            "</div>" +
          "</div>" +
        "</div>" +
        '<div class="sheet-foot" style="border-top:1px solid var(--line);padding-top:12px">' +
          '<button class="btn btn-ghost" style="flex:1">' + ic("edit") + "修改信息</button>" +
          '<button class="btn btn-primary" style="flex:1.15">' + ic("check") + "确认入库</button>" +
        "</div>" +
      "</section>"
  });

  /* ---------------- 05 入库成功 · 写 NFC 标签 ---------------- */
  SCREENS.push({
    id: "saved-tag", short: "入库与写标签", title: "入库成功 · 药板数量与 NFC 写标签", src: "EntryScreen.kt · SavedMedicineCard / TagWrite 状态机",
    tag: "主页面状态 / 保存后", tagCls: "",
    html:
      CAM() +
      '<div class="app-page" style="pointer-events:none">' +
        SB() +
        '<div class="page-body" style="gap:10px;padding-top:2px;pointer-events:auto">' +
          '<div class="topbar" style="padding:2px 2px 0;gap:10px">' +
            BACK("主页") +
            '<span class="cam-title-pill" style="height:44px;font-size:21px">录入药品</span>' +
          "</div>" +
          '<div style="display:grid;grid-template-columns:0.82fr 1.18fr;gap:12px;flex:1;min-height:0">' +
            /* 左：完成摘要 */
            '<section class="float-card m-col" style="gap:10px;padding:16px 18px">' +
              '<div class="m-row g12"><div class="badge badge-ok is-60">' + ic("checkCircle", "ic-30") + "</div>" +
                '<div><div style="font-size:24px;font-weight:900">入库成功</div><div class="m-sub" style="margin-top:2px">药品档案与照片已保存到本机</div></div></div>' +
              '<div class="card card-tight" style="background:var(--surface-2);box-shadow:none;padding:11px 14px">' +
                '<div style="font-size:18px;font-weight:900">阿托伐他汀钙片</div>' +
                '<div class="m-sub m-num" style="font-size:13.5px;margin-top:2px">20mg × 28片 · 效期 2027-03</div>' +
                '<div class="m-caption" style="margin-top:4px">照片：正面 / 效期 / 条码 共 3 张已关联</div>' +
              "</div>" +
              '<div class="thumb-row" style="gap:8px">' +
                '<div class="thumb" style="width:96px;height:64px">' + PKG({ small: true }) + '<span class="thumb-cap">正面</span></div>' +
                '<div class="thumb" style="width:96px;height:64px;background:linear-gradient(150deg,#eef3f8,#dbe4ee)"><span style="position:absolute;left:12%;right:12%;top:42%;height:6px;border-radius:3px;background:#33465c"></span><span class="thumb-cap">效期</span></div>' +
                '<div class="thumb" style="width:96px;height:64px"><span style="position:absolute;left:14%;right:14%;top:26%;bottom:24%;background:repeating-linear-gradient(90deg,#1c2c40 0 2px,transparent 2px 4px,#1c2c40 4px 6px,transparent 6px 10px)"></span><span class="thumb-cap">条码</span></div>' +
              "</div>" +
              '<div style="flex:1"></div>' +
              '<div class="banner banner-compact">' + ic("box", "ic-18") + "<span>药组-批次-药板三层档案已建立</span></div>" +
            "</section>" +
            /* 右：写标签卡 */
            '<section class="float-card m-col" style="gap:10px;padding:15px 18px">' +
              '<div class="m-spread"><div class="m-h2" style="font-size:22px">绑定 NFC 标签</div>' +
                '<span class="tag tag-primary">共 3 板 · 已贴 2 板</span></div>' +
              /* 药板进度 */
              '<div class="m-row g8">' +
                '<span class="tag tag-ok" style="height:34px">第 1 板 ✓</span>' +
                '<span class="tag tag-ok" style="height:34px">第 2 板 ✓</span>' +
                '<span class="tag tag-primary" style="height:34px">第 3 板 写入中</span>' +
              "</div>" +
              '<div class="banner banner-compact" style="background:var(--primary-soft);color:var(--primary-soft-ink)">' +
                ic("contactless", "ic-20") + "<span>请把第 3/3 板标签靠近手机背面…</span></div>" +
              /* 模拟 NFC 感应区 */
              '<div style="flex:1;min-height:0;border-radius:var(--r-control);border:2px dashed var(--line-strong);display:flex;flex-direction:column;align-items:center;justify-content:center;gap:8px;background:color-mix(in srgb,var(--primary) 5%,transparent)">' +
                '<span class="nfc-pulse" style="width:74px;height:74px;border-radius:50%;display:grid;place-items:center;background:var(--primary-soft);color:var(--primary-soft-ink)">' + ic("contactless", "ic-32") + "</span>" +
                '<div class="m-sub" style="font-size:14px">保持标签贴近，写入后自动回读校验</div>' +
              "</div>" +
              '<div class="m-row g10">' +
                '<button class="btn btn-ghost" style="flex:1;height:48px">暂停写标签</button>' +
                '<button class="btn btn-primary" style="flex:1.2;height:48px">' + ic("tag") + "继续写第 3 板标签</button>" +
              "</div>" +
              '<button class="btn btn-outline btn-block" style="height:44px">继续录入下一个</button>' +
            "</section>" +
          "</div>" +
        "</div>" +
        BALL +
      "</div>"
  });

  function keyInfoRow(k, v, evidence, strong) {
    return '<div style="padding:8px 0;border-bottom:1px dashed var(--line)">' +
      '<div class="m-row" style="gap:10px"><span style="width:74px;flex:none;font-size:13.5px;color:var(--text-2);font-weight:600">' + k + "</span>" +
      '<span class="m-num" style="flex:1;font-size:' + (strong ? "18px" : "16px") + ';font-weight:900;color:var(--text)">' + v + "</span></div>" +
      '<div class="m-caption" style="margin:3px 0 0 84px;display:flex;align-items:center;gap:5px">' + ic("image", "ic-14") + evidence + "</div></div>";
  }

  function frameThumb(cap, referenced, time) {
    return '<div class="thumb ' + (referenced ? "is-referenced" : "") + '" style="width:100%;height:auto;aspect-ratio:1.5;min-height:0">' +
      PKG({ small: true }) +
      '<span style="position:absolute;top:5px;left:7px;font-size:10px;font-weight:800;color:#fff;background:rgba(8,12,18,.62);padding:2px 7px;border-radius:99px">' + time + "</span>" +
      '<span class="thumb-cap">' + cap + "</span></div>";
  }

  /* ---------------- 05 碰一碰 · 待机空态 ---------------- */
  SCREENS.push({
    id: "recognize-empty", short: "碰一碰待机", title: "05 · 碰一碰识别 · 待机空态", src: "RecognitionScreen.kt · EmptyCard",
    tag: "主页面 / RECOGNITION 空态", tagCls: "",
    html:
      SB() +
      '<div class="page-body" style="gap:12px">' +
        '<div class="topbar" style="padding:6px 4px 0">' + BACK("主页") +
          '<div class="tb-titles"><div class="tb-title">识别结果</div></div></div>' +
        '<div class="card" style="flex:1;display:flex;align-items:center;padding:22px 30px">' +
          '<div class="m-row g20" style="align-items:center;width:100%">' +
            '<div class="ring is-recog is-112">' + ic("contactless", "ic-32") + "</div>" +
            '<div style="flex:1;min-width:0">' +
              '<div style="font-size:31px;font-weight:900;line-height:1.25">请把贴有标签的药品靠近手机</div>' +
              '<div class="m-sub" style="font-size:16px;line-height:1.55;margin-top:8px;max-width:760px">' +
                "碰一下马上显示药名、有效期和能不能吃；有疑问可点右下角麦克风直接问</div>" +
            "</div>" +
            '<div class="m-col g10" style="flex:none;width:230px">' +
              '<div class="banner banner-recog" style="font-size:13.5px">' + ic("shield", "ic-20") + "<span>NFC 标签离线可读，无需联网</span></div>" +
              '<div class="banner" style="font-size:13.5px">' + ic("mic", "ic-20") + "<span>语音问答助手随时可用</span></div>" +
            "</div>" +
          "</div>" +
        "</div>" +
      "</div>" + BALL
  });

  /* ---------------- 06 碰一碰 · 识别结果 ---------------- */
  SCREENS.push({
    id: "recognize-result", short: "识别结果", title: "06 · 碰一碰识别 · 药品结果", src: "RecognitionScreen.kt · ResultContent",
    tag: "主页面 / RECOGNITION 结果态", tagCls: "",
    html:
      SB() +
      '<div class="page-body" style="gap:11px">' +
        '<div class="topbar" style="padding:4px 4px 0">' + BACK("主页") +
          '<div class="tb-titles"><div class="tb-title">识别结果</div></div></div>' +
        '<div style="display:grid;grid-template-columns:1.08fr 0.92fr;gap:14px;flex:1;min-height:0">' +
          /* 左：药品主卡 */
          '<section class="card m-col" style="gap:10px;padding:16px 20px">' +
            '<div class="m-row g16" style="align-items:center">' +
              '<div class="ring is-92">' + ic("checkCircle", "ic-32") + "</div>" +
              '<div style="flex:1;min-width:0">' +
                '<div style="font-size:32px;font-weight:900;line-height:1.18">阿托伐他汀钙片</div>' +
                '<div class="m-sub" style="font-size:18px;margin-top:3px">20mg × 28片 · 辉瑞制药</div>' +
                '<div class="m-row g6 m-sub" style="font-size:17px;margin-top:3px;color:var(--text-2)">' + ic("calendar", "ic-18") + '<span class="m-num">有效期至 2027-03</span></div>' +
                '<div style="font-size:17px;font-weight:700;margin-top:2px">药板 第 2 板</div>' +
              "</div>" +
            "</div>" +
            '<div class="banner banner-ok" style="font-size:16px">' + ic("checkCircle") + "<span>可以放心使用</span></div>" +
            '<div class="banner" style="font-size:15px">' + ic("info") + "<span>已在本地药箱找到对应档案（第 1 盒）</span></div>" +
          "</section>" +
          /* 右：助手提示 + 操作 */
          '<section class="m-col" style="gap:10px;min-height:0">' +
            '<div class="banner" style="font-size:15.5px;padding:12px 16px;line-height:1.5;align-items:flex-start">' +
              ic("mic") + "<span>有疑问？点屏幕右下角麦克风，直接说话问助手</span></div>" +
            '<div class="card m-col" style="gap:10px;flex:1;justify-content:center">' +
              '<div class="m-row g12"><div class="badge badge-recog is-48">' + ic("volume", "ic-24") + "</div>" +
                '<div class="m-sub" style="font-size:14.5px;line-height:1.5">已为您语音播报药品名称与效期，可重听或查看说明书要点</div></div>' +
              '<div class="m-row g10"><button class="btn btn-ghost" style="flex:1;height:50px">' + ic("volume") + "重听播报</button>" +
              '<button class="btn btn-ghost" style="flex:1;height:50px">' + ic("shield") + "看说明书</button></div>" +
              '<button class="btn btn-outline btn-block" style="height:46px">返回主页</button>' +
            "</div>" +
          "</section>" +
        "</div>" +
      "</div>" + BALL
  });

  /* ---------------- 07 药品说明书（横屏左栏变体） ---------------- */
  SCREENS.push({
    id: "instruction", short: "说明书", title: "07 · 药品说明书（AI 要点 · 横屏双栏）", src: "DrugInstructionPanel.kt · LandscapeInstructionPanel",
    tag: "全屏面板 / 说明书", tagCls: "is-overlay",
    html:
      SB() +
      '<section class="sheet sheet-full" style="inset:6px">' +
        '<div style="display:grid;grid-template-columns:268px 1fr;flex:1;min-height:0">' +
          /* 左：操作栏 */
          '<div class="m-col" style="gap:11px;padding:16px 16px 14px;border-right:1px solid var(--line);background:var(--surface-2)">' +
            '<div class="m-row g10"><div class="seal">药</div><div class="m-h2" style="font-size:23px">药品说明书</div></div>' +
            '<div class="banner banner-warn banner-compact" style="align-items:flex-start">' + ic("alert", "ic-18") +
              "<span>由 AI 依据药名/包装码整理，非官方说明书；请以药盒内说明书和医嘱为准</span></div>" +
            '<div class="banner banner-bad banner-compact">' + ic("alert", "ic-18") + "<span>这次信息把握不大，请一定核对药盒说明书</span></div>" +
            '<div style="flex:1"></div>' +
            '<button class="btn btn-ghost btn-block">' + ic("refresh") + "重新查询</button>" +
            '<button class="btn btn-primary btn-block">' + ic("check") + "返回录入</button>" +
          "</div>" +
          /* 右：说明书章节 */
          '<div class="m-col" style="min-height:0">' +
            '<div class="sheet-head" style="padding-bottom:4px"><div class="sheet-title">阿托伐他汀钙片 · 说明书要点</div>' +
              '<button class="icon-btn" style="width:40px;height:40px;box-shadow:none">' + ic("x", "ic-20") + "</button></div>" +
            '<div class="sheet-body m-scroll" style="display:flex;flex-direction:column;gap:10px;padding-top:2px">' +
              instrSection("功能主治", "用于高胆固醇血症、混合型高脂血症；也用于冠心病和脑中风的防治。本品为处方药，具体是否适合请遵医嘱。") +
              instrSection("用法用量", "成人常用起始剂量 10mg 每日一次，剂量调整需间隔 4 周以上；可在一天中任何时间服用，不受进餐影响。") +
              instrSection("不良反应", "常见胃肠道不适、头痛、失眠；偶见血清氨基转移酶升高。若出现明显肌肉疼痛、无力或尿色加深，请立即停药并就医。") +
              instrSection("禁忌", "对本品过敏者、活动性肝病患者、孕妇及哺乳期妇女禁用；饮酒过量或有肝病史者慎用。") +
              instrSection("贮藏", "密封，在干燥处保存（不超过 25℃）；请放在儿童不能接触的地方。有效期至 2027-03，过期请勿服用。") +
            "</div>" +
          "</div>" +
        "</div>" +
      "</section>"
  });

  function instrSection(title, body) {
    return '<div class="card card-tight" style="padding:12px 16px">' +
      '<div class="m-h3" style="font-size:16.5px;margin-bottom:4px;display:flex;align-items:center;gap:9px">' +
        '<span class="title-accent" style="height:19px"></span>' + title + "</div>" +
      '<div class="m-body" style="font-size:14.5px;line-height:1.72;color:var(--text-2)">' + body + "</div></div>";
  }

  /* ---------------- 08 我的药箱（列表） ---------------- */
  SCREENS.push({
    id: "inventory", short: "我的药箱", title: "08 · 我的药箱（搜索 / 筛选 / 效期卡片）", src: "InventoryScreen.kt · Screen.INVENTORY",
    tag: "主页面 / 路由 INVENTORY", tagCls: "",
    html:
      SB() +
      '<div class="page-body" style="gap:8px;padding-top:2px;padding-bottom:10px">' +
        '<div class="topbar" style="padding:2px 4px 0">' + BACK("主页") +
          '<div class="tb-titles"><div class="tb-title">我的药箱</div><div class="tb-sub">共 6 种药品</div></div>' +
          '<button class="icon-btn" style="width:46px;height:46px">' + ic("refresh", "ic-23") + "</button>" +
        "</div>" +
        '<div style="display:grid;grid-template-columns:1fr 1fr;gap:10px;flex:none">' +
          '<div class="banner banner-bad banner-compact" style="margin:0">' + ic("alert", "ic-18") + "<span>1 种药已过期，请勿服用</span></div>" +
          '<div class="banner banner-warn banner-compact" style="margin:0">' + ic("clock", "ic-18") + "<span>2 种药快到期，请优先使用</span></div>" +
        "</div>" +
        '<div class="search-box" style="height:44px">' + ic("search") + "<span>输入药名、规格、厂家或追溯码</span></div>" +
        '<div class="chip-row" style="height:38px">' +
          '<button class="chip is-on" style="height:38px">全部 <span class="n">6</span></button>' +
          '<button class="chip" style="height:38px;color:var(--bad-soft-ink)">已过期 <span class="n">1</span></button>' +
          '<button class="chip" style="height:38px;color:var(--warn-soft-ink)">快到期 <span class="n">2</span></button>' +
          '<button class="chip" style="height:38px;color:var(--ok-soft-ink)">放心用 <span class="n">3</span></button>' +
          '<button class="chip" style="height:38px">日期不明 <span class="n">0</span></button>' +
        "</div>" +
        '<div class="m-col m-scroll" style="gap:8px;flex:1;min-height:0;padding-right:4px;padding-bottom:66px">' +
          medCard("badge-bad", "alert", "阿莫西林胶囊", "0.25g × 24粒 · 华北制药", "×1 盒 · 最紧急效期 2025-11", "tag-bad", "已过期", "var(--bad)") +
          medCard("badge-warn", "clock", "布洛芬缓释胶囊", "0.3g × 20粒 · 中美史克", "×2 盒 · 最紧急效期 2026-01", "tag-warn", "快到期", "var(--warn)") +
          medCard("badge-ok", "checkCircle", "阿托伐他汀钙片", "20mg × 28片 · 辉瑞制药", "×3 盒 · 最紧急效期 2027-03", "tag-ok", "放心用", "var(--ok)") +
          medCard("badge-ok", "checkCircle", "苯磺酸氨氯地平片", "5mg × 7片 · 扬子江药业", "×1 盒 · 最紧急效期 2027-08", "tag-ok", "放心用", "var(--ok)") +
        "</div>" +
      "</div>" + BALL
  });

  function medCard(badgeCls, glyph, name, desc, meta, tagCls, tagText, accent) {
    return '<div class="med-card med-card-tight" style="--card-accent:' + accent + '">' +
      '<div class="badge is-48 ' + badgeCls + '">' + ic(glyph, "ic-24") + "</div>" +
      '<div class="mc-main"><div class="mc-name">' + name + "</div>" +
      '<div class="mc-desc">' + desc + "</div>" +
      '<div class="mc-meta"><span class="m-ellipsis" style="flex:1">' + meta + '</span>' +
      '<span class="tag ' + tagCls + '" style="height:32px;font-size:13.5px">' + tagText + ic("calendar", "ic-14") + "</span></div></div>" +
      '<span style="color:var(--text-3)">' + ic("arrowRight", "ic-22") + "</span></div>";
  }

  /* ---------------- 09 药箱详情 / 药板管理 ---------------- */
  SCREENS.push({
    id: "detail", short: "药品详情", title: "09 · 药品详情（药组-批次-药板三层）", src: "InventoryScreen.kt · MedicineDetailOverlay",
    tag: "全屏面板 / 详情与写标签", tagCls: "is-overlay",
    html:
      SB() +
      '<section class="sheet sheet-full" style="inset:6px">' +
        '<div class="sheet-head"><div class="sheet-title">药品详情</div>' +
          '<span class="tag tag-ok" style="height:32px">放心用 · 共 3 盒</span>' +
          '<button class="btn btn-ghost btn-sm" style="height:40px">' + ic("edit", "ic-16") + "编辑药品</button>" +
          '<button class="icon-btn" style="width:40px;height:40px;box-shadow:none">' + ic("x", "ic-20") + "</button>" +
        "</div>" +
        '<div class="two-pane" style="grid-template-columns:1.05fr 1fr">' +
          /* 左：药组摘要 + 批次列表 */
          '<div class="pane scroll" style="gap:9px;padding-right:2px">' +
            '<div class="card" style="padding:14px 16px">' +
              '<div class="m-row g12"><div class="badge badge-ok is-48">' + ic("capsule", "ic-24") + "</div>" +
                '<div style="flex:1"><div style="font-size:22px;font-weight:900;line-height:1.2">阿托伐他汀钙片</div>' +
                '<div class="m-sub" style="margin-top:2px">20mg × 28片 · 辉瑞制药</div></div></div>' +
              '<div class="divider" style="margin:10px 0 8px"></div>' +
              kvRow("药箱存量", "3 盒 · 9 板（已贴 6 板）") +
              kvRow("追溯码", "8100 0012 3456 7890 1234") +
            "</div>" +
            '<div class="m-caption" style="font-weight:900;letter-spacing:.08em;padding:2px 4px">批次 / 包装盒</div>' +
            packRow("第 1 盒", "2025-03 生产 · 2027-03 效期", "3 板 · 已贴 2", true, "var(--ok)") +
            packRow("第 2 盒", "2024-11 生产 · 2026-01 效期", "3 板 · 已贴 3", false, "var(--warn)") +
            packRow("第 3 盒", "2026-02 生产 · 2028-02 效期", "3 板 · 已贴 1", false, "var(--ok)") +
          "</div>" +
          /* 右：选中批次 + 药板 + 照片 */
          '<div class="pane" style="gap:9px">' +
            '<div class="card card-tight" style="padding:11px 15px">' +
              '<div class="m-spread"><div class="m-h3" style="font-size:17px">第 1 盒 · 药板</div>' +
                '<span class="tag tag-ok">效期 2027-03</span></div>' +
              '<div class="m-caption" style="margin-top:3px">每块药板对应一枚独立 NFC 标签</div>' +
            "</div>" +
            boardRow("第 1 板", "已贴 · A1B2-C3D4", true) +
            boardRow("第 2 板", "已贴 · E5F6-0718", true) +
            boardRow("第 3 板", "未贴标签", false) +
            '<div class="card card-tight" style="padding:11px 14px;flex:1;min-height:0;display:flex;flex-direction:column;gap:8px">' +
              '<div class="m-spread"><div class="m-h3" style="font-size:15.5px">入库照片</div><span class="m-caption">正面 / 效期 / 条码</span></div>' +
              '<div class="thumb-row" style="flex:1;min-height:0;align-items:stretch">' +
                '<div class="thumb" style="flex:1;width:auto;height:auto"><div style="position:absolute;inset:0">' + PKG({ small: true }) + '</div><span class="thumb-cap">正面 · 2.0s</span></div>' +
                '<div class="thumb" style="flex:1;width:auto;height:auto;background:linear-gradient(150deg,#eef3f8,#dbe4ee)"><div style="position:absolute;left:10%;right:10%;top:30%;height:8px;border-radius:4px;background:#33465c"></div><div style="position:absolute;left:10%;right:26%;top:48%;height:6px;border-radius:4px;background:#8fa1b5"></div><span class="thumb-cap">效期喷码</span></div>' +
                '<div class="thumb" style="flex:1;width:auto;height:auto"><div style="position:absolute;left:12%;right:12%;top:24%;bottom:22%;background:repeating-linear-gradient(90deg,#1c2c40 0 2px,transparent 2px 4px,#1c2c40 4px 6px,transparent 6px 10px)"></div><span class="thumb-cap">追溯条码</span></div>' +
              "</div>" +
            "</div>" +
            '<div class="m-row g10">' +
              '<button class="btn btn-soft" style="flex:1;height:46px">' + ic("tag") + "补写第 3 板标签</button>" +
              '<button class="btn btn-danger-ghost" style="height:46px;padding:0 18px">' + ic("trash") + "删除</button>" +
            "</div>" +
          "</div>" +
        "</div>" +
      "</section>"
  });

  function kvRow(k, v) {
    return '<div class="kv-row"><span class="kv-k">' + k + '</span><span class="kv-v m-num">' + v + "</span></div>";
  }

  function packRow(name, desc, meta, selected, accent) {
    return '<div class="med-card" style="padding:11px 15px;--card-accent:' + accent + ';outline:' + (selected ? "2px solid var(--primary)" : "none") + ';outline-offset:-1px">' +
      '<div class="m-col m-flex1" style="gap:2px"><div style="font-size:17.5px;font-weight:900">' + name + (selected ? ' <span class="tag tag-primary" style="height:24px;font-size:11.5px;margin-left:4px">当前</span>' : "") + "</div>" +
      '<div class="m-sub m-num" style="font-size:13px">' + desc + "</div>" +
      '<div class="m-caption" style="font-size:12px;margin-top:1px">' + meta + "</div></div>" +
      ic("arrowRight", "ic-20") + "</div>";
  }

  function boardRow(name, uid, written) {
    return '<div class="m-row g12 card card-tight" style="padding:10px 15px">' +
      '<span class="badge ' + (written ? "badge-ok" : "badge-unknown") + ' is-48" style="width:42px;height:42px;border-radius:14px">' + ic(written ? "check" : "tag", "ic-20") + "</span>" +
      '<div class="m-flex1"><div style="font-size:16.5px;font-weight:800">' + name + "</div>" +
      '<div class="m-caption m-mono" style="font-size:12px">' + uid + "</div></div>" +
      (written
        ? '<button class="btn btn-ghost btn-sm">重写标签</button>'
        : '<button class="btn btn-primary btn-sm">' + ic("tag", "ic-15") + "写标签</button>") +
    "</div>";
  }

  /* ---------------- 10 AI 识别设置 ---------------- */
  SCREENS.push({
    id: "settings", short: "AI 设置", title: "10 · AI 识别设置（密钥 / 模型 / 连通性）", src: "AiSettingsDialog.kt",
    tag: "全屏弹窗 / 设置", tagCls: "is-overlay",
    html:
      SB() +
      '<div class="scrim is-strong"></div>' +
      '<section class="sheet sheet-full" style="inset:14px 26px">' +
        '<div class="sheet-head"><div class="sheet-title">AI 识别设置</div>' +
          '<span class="tag tag-ok">' + ic("checkCircle", "ic-14") + "连接正常</span>" +
          '<span style="flex:1"></span>' +
          '<button class="btn btn-soft btn-sm" style="height:40px">' + ic("sparkles", "ic-16") + "测试连接</button>" +
          '<button class="btn btn-ghost btn-sm" style="height:40px">取消</button>' +
          '<button class="btn btn-primary btn-sm" style="height:40px">保存</button>' +
        "</div>" +
        '<div class="two-pane no-divider" style="grid-template-columns:1fr 1.15fr;gap:18px">' +
          '<div class="pane" style="gap:11px">' +
            settingField("AI 密钥", '<span class="m-mono">sk-•••• •••• •••• 7Q2X</span>', true) +
            settingField("接口地址", '<span class="m-mono" style="font-size:13.5px">https://dashscope.aliyuncs.com/compatible-mode/v1</span>', false) +
            settingField("识别模型", "qwen-vl-max（视觉理解）", false) +
            '<div class="m-row g12">' +
              '<div class="card card-tight m-flex1" style="padding:10px 14px"><div class="m-caption">温度 Temperature</div><div style="font-size:19px;font-weight:900" class="m-num">0.2</div></div>' +
              '<div class="card card-tight m-flex1" style="padding:10px 14px"><div class="m-caption">最大输出 Tokens</div><div style="font-size:19px;font-weight:900" class="m-num">32768</div></div>' +
            "</div>" +
            '<div class="banner banner-compact">' + ic("shield", "ic-18") + "<span>密钥仅保存在本机应用私有存储，不会上传，也不会写入日志</span></div>" +
          "</div>" +
          '<div class="pane" style="gap:9px">' +
            '<div class="m-spread"><div class="m-h3" style="font-size:16px">可用模型</div>' +
              '<button class="btn btn-ghost btn-sm">' + ic("refresh", "ic-15") + "获取模型</button></div>" +
            '<div class="m-col m-scroll" style="gap:7px;flex:1;min-height:0;padding-right:2px">' +
              modelRow("qwen-vl-max", "视觉理解 · 推荐", true) +
              modelRow("qwen-vl-max-latest", "视觉理解 · 最新快照", false) +
              modelRow("qwen-vl-plus", "视觉理解 · 均衡", false) +
              modelRow("qwen3-max", "文本推理", false) +
              modelRow("qwen-plus", "文本推理 · 轻量", false) +
            "</div>" +
          "</div>" +
        "</div>" +
      "</section>"
  });

  function settingField(label, valueHtml, masked) {
    return '<div class="card card-tight" style="padding:11px 15px">' +
      '<div class="m-caption" style="font-weight:800;letter-spacing:.05em;margin-bottom:5px">' + label + "</div>" +
      '<div class="m-row" style="font-size:15px;font-weight:700;gap:8px">' + valueHtml +
        (masked ? '<span style="margin-left:auto;color:var(--text-3)">' + ic("edit", "ic-16") + "</span>" : "") +
      "</div></div>";
  }

  function modelRow(name, desc, selected) {
    return '<div class="model-row' + (selected ? " is-on" : "") + '">' +
      '<span class="badge badge-soft-primary is-48" style="width:38px;height:38px;border-radius:12px">' + ic("sparkles", "ic-19") + "</span>" +
      '<div class="m-flex1"><div class="m-mono" style="font-size:13.5px;font-weight:800">' + name + "</div>" +
      '<div class="m-caption" style="font-size:11.5px">' + desc + "</div></div>" +
      (selected ? '<span class="mr-check">' + ic("checkCircle", "ic-20") + "</span>" : "") +
    "</div>";
  }

  /* ---------------- 11 拍照扫码 ---------------- */
  SCREENS.push({
    id: "scan", short: "拍照扫码", title: "11 · 拍照扫码（条码 / 追溯码）", src: "BarcodeScanDialog.kt",
    tag: "全屏弹窗 / 相机扫码", tagCls: "is-overlay",
    html:
      SB(true) +
      CAM({
        full: true, scan: true,
        children:
          '<div class="cam-topbar" style="top:38px">' +
            '<button class="btn btn-white" style="height:44px;padding:0 18px">取消</button>' +
            '<span class="cam-title-pill" style="height:42px;font-size:19px">拍照扫码</span>' +
            '<span style="flex:1"></span>' +
            '<button class="icon-btn is-dark-glass" style="width:44px;height:44px">' + ic("flash", "ic-22") + "</button>" +
          "</div>" +
          '<div class="scan-frame" style="top:44%;width:400px;height:218px">' +
            '<div class="roi" style="inset:0;border-radius:18px;box-shadow:none"><span class="corner-b"></span><span class="corner-b2"></span></div>' +
            '<div class="scan-line"></div>' +
          "</div>" +
          '<div class="cam-bottombar" style="flex-direction:column;align-items:stretch;gap:9px;left:50%;right:auto;transform:translateX(-50%);bottom:14px;width:620px">' +
            '<div class="float-card" style="display:flex;align-items:center;gap:14px;padding:12px 18px;border-radius:20px">' +
              '<div class="badge badge-ok is-48">' + ic("checkCircle", "ic-24") + "</div>" +
              '<div class="m-flex1"><div class="m-caption">已识别条码</div>' +
                '<div class="m-mono" style="font-size:21px;font-weight:900;letter-spacing:.1em;line-height:1.25">6901 2345 6789 0</div></div>' +
              '<span class="tag tag-primary">EAN-13</span>' +
            "</div>" +
            '<div class="m-row g10"><button class="btn btn-white" style="flex:1;height:48px">' + ic("refresh", "ic-20") + "重新扫描</button>" +
            '<button class="btn btn-primary" style="flex:1.3;height:48px">' + ic("search") + "开始识别</button></div>" +
          "</div>"
      })
  });

  /* ---------------- 12 手动输入条码 ---------------- */
  SCREENS.push({
    id: "barcode-input", short: "条码输入", title: "12 · 条码 / 追溯码手动输入", src: "BarcodeInputDialog.kt",
    tag: "居中弹窗 / 手动输入", tagCls: "is-overlay",
    html:
      CAM() +
      '<div class="scrim is-strong"></div>' +
      '<section class="sheet sheet-center" style="width:600px">' +
        '<div class="sheet-head" style="padding-top:20px">' +
          '<div class="badge badge-recog is-48">' + ic("keyboard", "ic-24") + "</div>" +
          '<div class="sheet-title" style="font-size:23px">条码 / 追溯码识别</div>' +
        "</div>" +
        '<div class="sheet-body" style="padding-bottom:6px">' +
          '<div class="field" style="margin:4px 0 8px"><span class="f-label">包装码</span>' +
            '<div class="f-input m-mono" style="font-size:18px;letter-spacing:.08em">6901234567890</div></div>' +
          '<div class="m-sub" style="font-size:13.5px;line-height:1.6;padding:0 2px 8px">支持药盒上的商品条码（EAN-13），以及 20 位药品追溯码；输入后点「开始识别」。</div>' +
        "</div>" +
        '<div class="sheet-foot">' +
          '<button class="btn btn-ghost" style="flex:1">取消</button>' +
          '<button class="btn btn-primary" style="flex:1.25">' + ic("search") + "开始识别</button>" +
        "</div>" +
      "</section>"
  });

  /* ---------------- 13 日期选择器 ---------------- */
  SCREENS.push({
    id: "date-picker", short: "日期选择", title: "13 · 适老大格日期选择器（按月 / 具体日期）", src: "components/ElderlyDatePicker.kt",
    tag: "居中弹窗 / 日期选择", tagCls: "is-overlay",
    html:
      '<div style="position:absolute;inset:0;background:var(--bg)"></div>' +
      '<div class="scrim is-strong"></div>' +
      '<section class="sheet sheet-center" style="width:680px">' +
        '<div class="sheet-head" style="padding-top:18px">' +
          '<div class="sheet-title">选择有效期</div>' +
          '<button class="icon-btn" style="width:42px;height:42px;box-shadow:none">' + ic("x", "ic-20") + "</button>" +
        "</div>" +
        '<div class="sheet-body" style="display:flex;flex-direction:column;gap:12px">' +
          '<div class="m-spread">' +
            '<button class="icon-btn" style="width:46px;height:46px;box-shadow:none;border-color:var(--line)">' + ic("back", "ic-22") + "</button>" +
            '<div style="font-size:27px;font-weight:900" class="m-num">2027 年</div>' +
            '<button class="icon-btn" style="width:46px;height:46px;box-shadow:none;border-color:var(--line);transform:rotate(180deg)">' + ic("back", "ic-22") + "</button>" +
            '<span class="tag tag-primary" style="height:34px;font-size:14px">按月选择</span>' +
          "</div>" +
          '<div class="month-grid">' +
            ["1 月", "2 月", "3 月", "4 月", "5 月", "6 月", "7 月", "8 月", "9 月", "10 月", "11 月", "12 月"]
              .map(function (m, i) { return '<button class="month-btn' + (i === 2 ? " is-on" : "") + '">' + m + "</button>"; }).join("") +
          "</div>" +
          '<div class="m-caption" style="text-align:center">有效期通常只精确到月份；需要具体日期时点左下角切换</div>' +
        "</div>" +
        '<div class="sheet-foot">' +
          '<button class="btn btn-ghost" style="flex:1">' + ic("calendar") + "选具体日期</button>" +
          '<button class="btn btn-outline" style="flex:0.8">取消</button>' +
          '<button class="btn btn-primary" style="flex:1.1">确定</button>' +
        "</div>" +
      "</section>"
  });

  /* ---------------- 14 语音助手 ---------------- */
  SCREENS.push({
    id: "assistant", short: "语音助手", title: "14 · 语音问答助手（ASR + 大模型 + TTS）", src: "assistant/AssistantOverlay.kt · AssistantController",
    tag: "右侧面板 / 全局助手", tagCls: "is-overlay",
    html:
      /* 背景：识别结果页虚化 */
      SB() +
      '<div class="page-body" style="filter:blur(1.5px);opacity:.55;pointer-events:none">' +
        '<div class="topbar">' + BACK("主页") + '<div class="tb-titles"><div class="tb-title">识别结果</div></div></div>' +
        '<div class="card" style="height:200px"></div>' +
      "</div>" +
      '<div class="scrim"></div>' +
      '<section class="sheet sheet-right">' +
        '<div class="sheet-head" style="padding-bottom:8px">' +
          '<div class="badge" style="width:52px;height:52px;border-radius:17px">' + ic("mic", "ic-26") + "</div>" +
          '<div style="flex:1;min-width:0"><div class="sheet-title" style="font-size:24px">语音助手</div>' +
            '<span class="tag tag-primary" style="margin-top:5px;max-width:100%;overflow:hidden"><span class="m-ellipsis">当前：识别结果 · 阿托伐他汀钙片</span></span></div>' +
          '<button class="icon-btn" style="width:46px;height:46px;box-shadow:none">' + ic("x", "ic-24") + "</button>" +
        "</div>" +
        '<div class="sheet-body" style="display:flex;flex-direction:column;gap:9px;padding-top:2px">' +
          '<div class="banner banner-compact" style="align-items:flex-start">' + ic("info", "ic-18") +
            "<span>不用选问题，直接说话。例如：这个药怎么吃？过期了吗？也可以说：打开药箱、去录入药品。</span></div>" +
          '<div class="chat-area">' +
            '<div class="bubble-row"><div class="bubble is-user"><span class="b-who">您说</span>这个药怎么吃？需要注意什么？</div></div>' +
            '<div class="bubble-row"><div class="bubble is-bot"><span class="b-who">助手</span>' +
              "阿托伐他汀钙片通常每日一次、每次 20mg，建议固定在晚间服用；服药期间尽量避免大量饮用西柚汁。若出现不明原因的肌肉酸痛或无力，请及时就医。</div></div>" +
            '<div class="bubble-row"><div class="bubble is-user"><span class="b-who">您说</span>那它过期了吗？</div></div>' +
            '<div class="bubble-row"><div class="bubble is-bot"><span class="b-who">助手</span>这盒药的有效期到 2027 年 3 月，现在仍在有效期内，可以放心按医嘱服用。</div></div>' +
            '<div class="bubble-row"><div class="bubble is-user" style="opacity:.75"><span class="b-who">您说：正在听…</span></div></div>' +
          "</div>" +
          '<div class="m-row g10" style="min-height:34px;flex:none">' +
            '<span class="cam-pill" style="background:var(--primary-soft);color:var(--primary-soft-ink);border-color:transparent">' +
              '<span class="spinner" style="border-color:color-mix(in srgb,var(--primary-soft-ink) 30%,transparent);border-top-color:var(--primary-soft-ink)"></span>正在听，请直接说出问题</span>' +
            '<span class="m-caption" style="margin-left:auto">流式识别 · 流式播报</span>' +
          "</div>" +
        "</div>" +
        '<div class="sheet-foot">' +
          '<button class="btn btn-primary" style="flex:1.5;height:52px">' + ic("mic") + "打断重说</button>" +
          '<button class="btn btn-ghost" style="flex:1;height:52px">关闭</button>' +
        "</div>" +
      "</section>"
  });

  /* ---------------- 15 组件库 / 状态规范 ---------------- */
  SCREENS.push({
    id: "kit", short: "组件规范", title: "15 · 组件与状态规范（Design Kit）", src: "components/HealthComponents.kt · ElderlyPalette",
    tag: "设计系统 / 组件陈列", tagCls: "is-component",
    html:
      SB() +
      '<div class="app-page"><div class="page-body m-scroll" style="gap:12px;padding-top:4px">' +
        '<div class="m-row g12" style="flex:none"><span class="title-accent" style="height:30px"></span>' +
          '<div><div class="m-h1" style="font-size:27px">组件与状态规范</div>' +
          '<div class="m-caption" style="margin-top:2px">适老尺度：正文 ≥15px（真机 24sp 基准）· 主按钮高 ≥48 · 触控目标 ≥44 · 状态色全局统一</div></div></div>' +
        '<div class="kit-grid" style="flex:none">' +
          '<div class="kit-cell kit-span-4"><div class="kc-title">Buttons 按钮</div><div class="kit-row">' +
            '<button class="btn btn-primary btn-sm">主要操作</button>' +
            '<button class="btn btn-soft btn-sm">浅色主操作</button>' +
            '<button class="btn btn-ghost btn-sm">次要按钮</button>' +
            '<button class="btn btn-outline btn-sm">描边按钮</button>' +
            '<button class="btn btn-danger btn-sm">删除</button>' +
          "</div><div class=\"kit-row\">" +
            '<button class="btn btn-primary" style="height:44px;font-size:14.5px;flex:1">确认入库</button>' +
            '<button class="icon-btn" style="width:44px;height:44px">' + ic("camera", "ic-22") + "</button>" +
            '<button class="icon-btn" style="width:44px;height:44px">' + ic("mic", "ic-22") + "</button>" +
          "</div></div>" +
          '<div class="kit-cell kit-span-4"><div class="kc-title">Status 状态色</div><div class="kit-row">' +
            '<span class="tag tag-ok">' + ic("checkCircle", "ic-14") + "放心用</span>" +
            '<span class="tag tag-warn">' + ic("clock", "ic-14") + "快到期</span>" +
            '<span class="tag tag-bad">' + ic("alert", "ic-14") + "已过期</span>" +
            '<span class="tag tag-unknown">' + ic("info", "ic-14") + "日期不明</span>" +
            '<span class="tag tag-primary">主色</span><span class="tag tag-recog">识别色</span>' +
          "</div><div class=\"kit-row\">" +
            '<div class="badge badge-ok is-48">' + ic("check", "ic-22") + "</div>" +
            '<div class="badge badge-warn is-48">' + ic("clock", "ic-22") + "</div>" +
            '<div class="badge badge-bad is-48">' + ic("alert", "ic-22") + "</div>" +
            '<div class="badge badge-unknown is-48">' + ic("info", "ic-22") + "</div>" +
            '<div class="badge badge-recog is-48">' + ic("contactless", "ic-22") + "</div>" +
          "</div></div>" +
          '<div class="kit-cell kit-span-4"><div class="kc-title">Rings 状态环</div><div class="kit-row" style="justify-content:space-around">' +
            '<div class="ring is-92" style="width:72px;height:72px;border-width:9px">' + ic("checkCircle", "ic-28") + "</div>" +
            '<div class="ring is-warn" style="width:72px;height:72px;border-width:9px">' + ic("clock", "ic-28") + "</div>" +
            '<div class="ring is-bad" style="width:72px;height:72px;border-width:9px">' + ic("alert", "ic-28") + "</div>" +
            '<div class="ring is-recog" style="width:72px;height:72px;border-width:9px">' + ic("contactless", "ic-28") + "</div>" +
          "</div></div>" +
          '<div class="kit-cell kit-span-6"><div class="kc-title">Form 表单 / 搜索 / 步进</div>' +
            '<div class="search-box" style="height:44px">' + ic("search", "ic-20") + "<span>输入药名、规格、厂家或追溯码</span></div>" +
            '<div class="field is-dense"><span class="f-label">有效期至</span><div class="f-input m-num">2027-03' + ic("calendar") + "</div></div>" +
            '<div class="kit-row" style="justify-content:space-between"><div class="stepper"><button class="step-btn">−</button><span class="step-val">2</span><button class="step-btn">+</button></div>' +
            '<span class="m-caption">药板数量步进器（每板一枚 NFC 标签）</span></div>' +
          "</div>" +
          '<div class="kit-cell kit-span-6"><div class="kc-title">Chips / Banners 筛选与提示</div>' +
            '<div class="chip-row"><button class="chip is-on" style="height:38px">全部 <span class="n">6</span></button>' +
              '<button class="chip" style="height:38px">已过期 <span class="n">1</span></button>' +
              '<button class="chip" style="height:38px">快到期 <span class="n">2</span></button>' +
              '<button class="chip" style="height:38px">放心用 <span class="n">3</span></button></div>' +
            '<div class="banner banner-ok banner-compact">' + ic("checkCircle", "ic-18") + "<span>可以放心使用</span></div>" +
            '<div class="banner banner-warn banner-compact">' + ic("alert", "ic-18") + "<span>有 2 种药快到期，请优先使用</span></div>" +
            '<div class="banner banner-bad banner-compact">' + ic("alert", "ic-18") + "<span>有 1 种药已过期，请勿服用</span></div>" +
          "</div>" +
          '<div class="kit-cell kit-span-12"><div class="kc-title">Medicine Card 药箱列表卡（三态）</div>' +
            '<div style="display:grid;grid-template-columns:repeat(3,1fr);gap:10px">' +
              medCard("badge-bad", "alert", "阿莫西林胶囊", "0.25g × 24粒 · 华北制药", "×1 盒 · 2025-11", "tag-bad", "已过期", "var(--bad)") +
              medCard("badge-warn", "clock", "布洛芬缓释胶囊", "0.3g × 20粒 · 中美史克", "×2 盒 · 2026-01", "tag-warn", "快到期", "var(--warn)") +
              medCard("badge-ok", "checkCircle", "阿托伐他汀钙片", "20mg × 28片 · 辉瑞制药", "×3 盒 · 2027-03", "tag-ok", "放心用", "var(--ok)") +
            "</div></div>" +
        "</div>" +
      "</div></div>"
  });

  /* ---------- 渲染 + 等比缩放 + 子导航 ---------- */
  function mount() {
    var gallery = document.getElementById("gallery");
    var nav = document.getElementById("subnav");
    if (!gallery) return;

    gallery.innerHTML = SCREENS.map(function (s, i) {
      return '<section class="board" id="' + s.id + '">' +
        '<div class="board-head"><div class="board-no">' + String(i + 1).padStart(2, "0") + "</div>" +
        '<div class="board-head-text"><h2>' + s.title.replace(/^\d+\s*·\s*/, "") + '</h2><p>' + s.src + "</p></div>" +
        '<div class="board-tag ' + s.tagCls + '">' + s.tag + "</div></div>" +
        '<div class="stage"><div class="device-wrap"><div class="device"><span class="device-cam"></span>' +
        '<div class="screen">' + s.html + "</div></div></div></div>" +
        (s.note ? '<p class="board-note">' + s.note + "</p>" : "") +
        "</section>";
    }).join("");

    if (nav) {
      nav.innerHTML = SCREENS.map(function (s, i) {
        return '<a class="subnav-chip" href="#' + s.id + '"><i>' + String(i + 1).padStart(2, "0") + "</i>" + s.short + "</a>";
      }).join("");
    }

    fitAll();
    window.addEventListener("resize", fitAll);

    // 跨页链接（index.html 的 board-chip）带 hash 进入时，画板由 JS 渲染，
    // 原生锚点滚动发生在渲染前会失效；渲染完成后补偿定位。
    function scrollToHash() {
      var id = location.hash ? location.hash.slice(1) : "";
      var el = id && document.getElementById(id);
      if (el) el.scrollIntoView({ block: "start", behavior: "auto" });
    }
    requestAnimationFrame(function () { setTimeout(scrollToHash, 60); });
    window.addEventListener("load", function () { setTimeout(scrollToHash, 120); });
    window.addEventListener("hashchange", function () { setTimeout(scrollToHash, 30); });

    var chips = nav ? Array.prototype.slice.call(nav.querySelectorAll(".subnav-chip")) : [];
    if ("IntersectionObserver" in window) {
      var obs = new IntersectionObserver(function (entries) {
        entries.forEach(function (e) {
          if (e.isIntersecting) {
            chips.forEach(function (c) { c.classList.toggle("is-active", c.getAttribute("href") === "#" + e.target.id); });
          }
        });
      }, { rootMargin: "-30% 0px -60% 0px", threshold: 0 });
      SCREENS.forEach(function (s) { var el = document.getElementById(s.id); if (el) obs.observe(el); });
    }
  }

  function fitAll() {
    var boards = document.querySelectorAll(".board");
    boards.forEach(function (b) {
      var stage = b.querySelector(".stage");
      var wrap = b.querySelector(".device-wrap");
      var dev = b.querySelector(".device");
      if (!stage || !wrap || !dev) return;
      var avail = stage.clientWidth - 48;
      var scale = Math.min(1, avail / 1280);
      wrap.style.width = 1280 * scale + "px";
      wrap.style.height = 600 * scale + "px";
      dev.style.transform = "scale(" + scale + ")";
    });
  }

  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", mount);
  else mount();
})();
