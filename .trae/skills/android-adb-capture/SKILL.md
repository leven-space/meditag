---
name: android-adb-capture
description: 通过本仓库 Android SDK/ADB 截取真机屏幕、拉取截图到本地查看，并可导出 UI 层级定位控件。需要查看 MediTag 真机界面、回归横屏/适老化布局、核对交互结果或配合用户手动测试时使用。
---

# Android ADB 真机截图回归

用于 MediTag 设备端（`device/`）真机调试。目标是快速拿到当前设备屏幕的可查看图片，并用 UI 层级补充精确坐标，避免凭感觉改 Compose 布局。

## 标准流程

1. 先确认用户已经把手机停在目标页面。配合人工测试时，只明确告诉用户要进入哪个页面/面板，等用户回复「好了」后再截图；不要抢着操作相册、输入法或系统选择器。
2. 运行截图脚本（脚本会自动查找 `adb`，不依赖当前 shell 的 PATH）：

   ```bash
   ./.trae/skills/android-adb-capture/scripts/adb_capture.sh /tmp/meditag_页面名.png
   ```

   不传参数时，截图保存到 `/tmp/meditag-screen-<时间>.png`。截图必须放在 `/tmp` 等仓库外目录，不要写入项目，避免产生未跟踪图片。
3. 使用 Read 工具读取生成的 PNG 查看界面；不要用 `cat` 或只看文件大小判断内容。
4. 需要精确文本、控件边界或判断当前窗口时，导出 UI 层级：

   ```bash
   ADB=/opt/homebrew/share/android-commandlinetools/platform-tools/adb
   "$ADB" shell uiautomator dump /sdcard/window.xml >/dev/null
   "$ADB" shell cat /sdcard/window.xml | tr '>' '>\n' \
     | grep -o 'text="[^"]*"[^>]*bounds="[^"]*"' | grep -v 'text=""'
   "$ADB" shell dumpsys window | grep mCurrentFocus | head -2
   ```

5. 点击坐标使用物理像素。优先从 UI dump 的 `bounds="[x1,y1][x2,y2]"` 取中心点；截图显示被缩放时，不要直接使用预览图里的坐标。
6. 截图后若要操作，先确认输入法、系统相册/照片选择器、权限弹窗等是否覆盖了应用；必要时先让用户手动完成系统 UI 选择。

## 设备与安装

- 查找 adb 的顺序：`PATH` → `ANDROID_HOME` / `ANDROID_SDK_ROOT` → `device/local.properties` 的 `sdk.dir` → Homebrew commandlinetools → `~/Library/Android/sdk`。
- 多设备时设置 `ANDROID_SERIAL=<serial>` 再运行脚本。
- 安装最新 Debug 包：

  ```bash
  cd device && ./gradlew :app:assembleDebug
  /opt/homebrew/share/android-commandlinetools/platform-tools/adb install -r \
    app/build/outputs/apk/debug/app-debug.apk
  ```

## 截图分析要点（MediTag）

- 横屏紧凑模式的判定高度是 `<480dp`；真机截图分辨率通常为 `2712x1220`，在 480dpi 下约 `904x407dp`。
- 药品说明书、识别结果、药箱详情等全屏遮罩要重点检查：标题/底部按钮是否挤占内容高度、免责条是否过高、滚动区域是否明确、字号是否仍满足适老化下限。
- 验证布局修改后，至少覆盖：横屏说明书首屏、滚动后的内容、返回/关闭/底部按钮可达性；如改动公共 `HealthOverlayPanel`，还要快速查看药箱详情与问答面板。
- 不要根据单张截图声称真机交互已通过；涉及点击、NFC、相机、相册选择时，以用户操作后的连续截图或 UI dump 为准。
