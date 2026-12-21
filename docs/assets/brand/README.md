# MediTag 安心药盒 · 品牌标识资源

Logo 方案：**方案1 · 感应胶囊**（橙色感应波纹 + 青色胶囊，寓意「NFC 碰一碰识别药品」）。

## 品牌色

| 用途 | 色值 | 说明 |
|------|------|------|
| 主色 Teal | `#047F92` | 胶囊、英文/中文名文字、界面主题色 |
| 强调色 Orange | `#FD9A3B` | 感应波纹，呼应 `Expiring` 临期语义 |
| 背景 | `#FFFFFF` | 图标画布底色 |

## 文件

| 文件 | 用途 |
|------|------|
| `meditag-logo.png` | 完整锁定版（符号 + MediTag + 安心药盒），800×643 |
| `meditag-mark.png` | 符号单独版（胶囊 + 波纹），512×512 方形白底 |

## 各端配置位置

- **网页看板**：`web/public/favicon.ico`、`favicon.png`、`apple-touch-icon.png`、`logo-mark.png`（页头）、`logo.png`；`web/index.html` 已挂 favicon 与 `theme-color`。
- **Android 设备侧**：`device/app/src/main/res/mipmap-*dpi/ic_launcher(_round).png` 与 `drawable-*dpi/ic_launcher_foreground.png`、`mipmap-anydpi-v26/ic_launcher(_round).xml`（自适应图标），`AndroidManifest.xml` 已配置 `android:icon` / `android:roundIcon`。
- **文档**：`README.md` 顶部展示 `meditag-logo.png`。
