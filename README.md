# Duo 壁纸

Retroid Pocket Duo Lite Plus 双屏壁纸 App。

导入一张图 → 双屏预览 → 一键设置上屏 / 下屏 / 上下屏，支持桌面 / 锁屏 / 共同。

- 设备：Retroid Pocket Duo Lite Plus
- 系统：Android 16（SDK 36）
- 上屏：display 0，1920 × 1080
- 下屏：display 2，1280 × 960
- 不需要 root
- 按需求不做动态壁纸，也不做下屏纯净模式

## 功能

- 单图导入，双屏实时预览
- **图片模式：单图跨屏 / 上下分开**
  - 单图跨屏：一张图连续铺到上下屏
  - 上下分开：上屏、下屏各选一张图，各自拖动/缩放
- 拖动、双指缩放，调整构图
- **画质增强**：Lanczos3 + Anime4K 风格边缘增强，低分辨率二次元图更锐
- 目标屏幕：上屏 / 下屏 / 上下屏
- 设置到：桌面 / 锁屏 / 共同
- 上屏直接设置，秒生效
- 下屏通过系统壁纸裁剪器设置；开启无障碍后可自动点“仅底部屏幕”，做到真正一键
- 记忆最后一张图（或上下两张图），重新打开 App 自动恢复预览
- App 固定在上屏工作；从下屏启动会自动回到上屏
- 下屏仍是系统 Launcher，图标会浮在壁纸上（按需求不做纯净模式）

![主界面](docs/screenshot-main.png)

## 组合支持矩阵

| 目标屏幕 | 桌面 | 锁屏 | 共同 |
|---|---|---|---|
| 上屏 | ✅ | ✅ | ✅ |
| 下屏 | ✅ | ❌ 下屏没有独立锁屏 | ⚠️ 只设置下屏桌面 |
| 上下屏 | ✅ | ⚠️ 只设置上屏锁屏 | ✅ 上屏桌面+锁屏，下屏桌面 |

说明：

- 这台机器的锁屏只在上屏，下屏没有独立锁屏壁纸通道。
- 选择“下屏 + 锁屏”会弹出说明，不会静默失败。
- 选择“上下屏 + 锁屏”会设置上屏锁屏，下屏跳过。
- 选择“下屏 + 共同”会设置下屏桌面，并提示下屏无锁屏。
- 系统锁屏关闭时，App 会提示“锁屏壁纸可能不会显示”。

## 使用

1. 打开 App，点“选择图片”。
2. 在左侧双屏预览里拖动/缩放，调整构图。
3. 选目标屏幕和设置类型。
4. 点“一键设置壁纸”。

### 下屏一键确认（推荐开启）

下屏壁纸必须由系统的 `com.android.wallpapercropper` 写入。普通 App 没有权限直接写下屏，所以默认会打开系统裁剪器，需要手动点一次右上角“仅底部屏幕”。

开启无障碍后，App 会自动完成这一步：

1. 点 App 右下角“下屏一键确认：未开启”。
2. 进入系统“无障碍 / 已下载的服务”。
3. 开启 **Duo 壁纸 · 下屏自动确认**。
4. 回到 App，状态变为“已开启 ✓”。

之后点“一键设置壁纸”，下屏会自动完成，不需要再点裁剪器。

> 无障碍服务只在设置下屏壁纸的几秒内工作，且只监听 `com.android.wallpapercropper`，点击完成后立即停止。

### 上下分开选图

1. 图片模式选“上下分开”。
2. 点“上屏图”和“下屏图”分别选图。
3. 两张图都可以在预览里单独拖动/缩放：点哪块屏幕，手势就作用在哪块。
4. 选“上下屏”后一键设置；上屏直接设置，下屏走系统裁剪器。

切换回“单图跨屏”时，会优先使用上屏图作为单图。

## 画质增强（Anime4K 风格）

导入图片后，App 会自动计算上下屏需要放大的倍数：

```text
上屏：max(1920 / 图片宽, 1080 / 图片高)
下屏：max(1280 / 图片宽, 960 / 图片高)
```

- 倍数 ≤ 1.03：提示“分辨率足够”，不处理。
- 倍数 > 1.03：默认开启增强。
- 底部“画质增强”勾选框可关闭；关闭后使用原图。
- “动漫”勾选框控制增强算法：
  - 勾选：**Anime4K 风格**的动漫增强
  - 取消：通用 Lanczos + 轻量锐化
- 右下角“已动漫增强 3.00× · 点击对比”可以打开原图/增强对比。
- 增强在后台线程执行，应用壁纸前会等它完成。

### 动漫增强做了什么

这是受 Anime4K 启发的轻量 CPU 实现，不是完整的 Anime4K CNN/GLSL：

1. Lanczos3 重采样
2. Sobel 检测线稿边缘
3. 只在线条/边缘附近做 unsharp，平面色块少动，减少噪点
4. 暗线额外加深，模拟 Anime4K 的 line darkening
5. 单像素增益限制在 ±36，减少白边和光晕

适合二次元线稿、色块、插画。

### 限制

- 这是**插值 + 边缘增强**，不是 AI 超分。
- 对 720p → 1080p 这类 1.5×–2× 场景改善明显。
- 对 240p/360p 这种 3× 以上，细节仍然有限，可能出现过锐边缘。
- 不增加模型、不增加 APK 体积、不需要网络。

![画质增强](docs/screenshot-enhance.png)

## 不保存切割后的壁纸

- 下屏图只写到 App 的 `cacheDir/bottom.png`，通过内置 `DuoFileProvider` 以临时 `content://` URI 交给系统裁剪器。
- 不写 `MediaStore`，不往相册 `Pictures/DuoWallpaper` 导出。
- 临时文件在 5 分钟后自动删除。
- 旧版本导出过的 `Pictures/DuoWallpaper` 已清理。

## 构建

本机没有常驻 Android SDK/JDK，项目使用便携工具链。

### 1. 准备工具链

```powershell
python .\setup_toolchain.py
```

会下载并解压：

- Microsoft OpenJDK 17
- Android build-tools 36
- Android platform 36（android.jar）

到 `toolchain/`，并生成 `toolchain/paths.json`。

### 2. 编译

PowerShell 默认禁止运行脚本，用：

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\build.ps1
```

产物：

```text
build/DuoWallpaper.apk
```

### 3. 安装

```powershell
adb install -r .\build\DuoWallpaper.apk
```

首次安装或签名变化时：

```powershell
adb uninstall com.rpduo.wallpaper
adb install .\build\DuoWallpaper.apk
```

> `debug.keystore` 在项目根目录，`build.ps1` 会复用它。不要删除，否则新 APK 签名会变，需要先卸载旧版。

## 实现说明

### 双屏预览

`DualPreviewView` 使用一个虚拟画布：

```text
1920 × 2040
├─ 上屏：0..1920   × 0..1080
└─ 下屏：320..1600 × 1080..2040（1280 × 960，水平居中）
```

一张图通过 `Matrix` 映射到虚拟画布，再从画布裁出上/下屏。上下屏共享同一组变换，所以拖动/缩放时构图是连续的。

### 上屏

```java
WallpaperManager.getInstance(context)
    .setBitmap(bitmap, null, true, which);
```

- 桌面：`FLAG_SYSTEM`
- 锁屏：`FLAG_LOCK`
- 共同：`FLAG_SYSTEM | FLAG_LOCK`

### 下屏

1. 把下屏图写入 `cacheDir/bottom.png`，通过 `DuoFileProvider` 生成临时 `content://` URI。
2. 用 `WallpaperManager.getCropAndSetWallpaperIntent(uri)` 构造系统裁剪 Intent。
3. 加 `FLAG_GRANT_READ_URI_PERMISSION | FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_MULTIPLE_TASK`，避免把主界面任务带到下屏。
4. `ActivityOptions.setLaunchDisplayId(2)` 启动到下屏。
5. 用户点“仅底部屏幕”，或无障碍服务自动点击。
6. 临时文件 5 分钟后删除，不写相册。

反编译确认：下屏壁纸由 OEM 私有 `android.util.SetSecondaryWallpaperUtils` 写入 `/data/user_de/0/com.android.systemui/secondary_wallpaper_ori`，普通 App 不能直接调用，所以必须借系统裁剪器。

### 无障碍自动确认

`AutoConfirmService`：

- 只在 `pending == true` 的 15 秒窗口内工作
- 只处理 `com.android.wallpapercropper`
- 遍历 `getWindows()` 查找 display 2 上的裁剪器窗口，避免 `getRootInActiveWindow()` 指向上屏
- **首次点击前先等 1.2 秒**，让裁剪器把图片解码/布局完成；否则第一次点击会空转，壁纸不生效
- 打开后做 250ms × 8 次重试，避免第一次打开时节点还没准备好
- 查找文本“仅底部屏幕” / “Only bottom screen”
- 优先 `ACTION_CLICK`，失败则用 `dispatchGesture` 点击节点中心

## 位置稳定性

- 取景矩阵会保存到 `SharedPreferences`。App 被系统重建、从后台回来或重新打开时，预览不会跳回中心，应用壁纸仍使用你最后调整的构图。
- 上屏 `setBitmap` 会传入整张图的 `visibleCropHint`，明确告诉系统“整张图都可见”，避免系统按自己的 desired size 二次裁切导致画面上下偏移。
- 下屏仍然经过系统裁剪器；裁剪器顶部的 ActionBar 会遮住图片最上方一小段，这是系统 UI，不是壁纸位置偏移。开启无障碍自动确认后，裁剪器会快速关闭。

## 已知限制

- **下屏没有独立锁屏**：本机锁屏只在上屏；下屏锁屏选项会提示不支持。
- **下屏需要系统裁剪器**：没开无障碍时，要在下屏点一次“仅底部屏幕”。
- **锁屏壁纸需要系统锁屏开启**：`lockscreen.disabled=1` 时，锁屏壁纸状态会写入，但不会显示。
- **系统升级/清数据可能重置下屏壁纸**：重新打开 App 应用一次即可。
- **无障碍服务在 App 更新/重装后可能需要重新开启**：系统会清除已安装服务的启用状态。
- **动漫增强是 Anime4K 风格，不是完整 Anime4K CNN**：3× 以上放大仍然有限，可能出现过锐边缘/光晕。
- **增强结果只放内存**：不写相册；关闭 App 后重新打开会按原图重新增强。
- **按需求不做**：动态壁纸、视频壁纸、下屏纯净模式。

## 已验证

- 上屏 1920 × 1080 桌面设置成功
- 下屏 1280 × 960 桌面设置成功
- 上屏锁屏设置成功（`dumpsys wallpaper` 中 `Lock wallpaper state` 变为 `SET_STATIC`）
- 上屏“共同”设置成功（`mWhich=3`）
- 下屏“桌面 / 共同”通过系统裁剪器设置成功
- 无障碍自动点击“仅底部屏幕”成功，主界面仍留在上屏
- 首次设置下屏（服务刚开启/刚安装后）也能自动完成
- 上下分开模式：两张不同图片分别显示/设置
- 设置下屏后相册 `Pictures/DuoWallpaper` 不再新增文件
- 640×360 测试图自动识别为 3.00×，Lanczos + 锐化后用于预览/壁纸
- 画质对比对话框可查看原图/增强图
- 下屏锁屏组合会弹出明确说明

## 项目结构

```text
app/src/main/
├── AndroidManifest.xml
├── java/com/rpduo/wallpaper/
│   ├── MainActivity.java          # 首页、选图、单图/分图、画质增强、应用
│   ├── DualPreviewView.java       # 双屏预览、单图/双图、手势、裁剪
│   ├── ImageEnhancer.java         # Lanczos3 + unsharp mask
│   ├── WallpaperApplier.java      # 上屏直设、下屏裁剪器
│   ├── DuoFileProvider.java       # 临时下屏图 content:// 提供者
│   └── AutoConfirmService.java    # 下屏自动确认（多 display 窗口扫描 + 重试）
└── res/
    ├── values/
    ├── xml/accessibility_service_config.xml
    └── mipmap-xxxhdpi/ic_launcher.png

build.ps1                          # aapt2 + javac + d8 + apksigner
setup_toolchain.py                 # 便携 JDK / build-tools / platform
方案.md                             # 前期技术方案与真机验证记录
docs/                              # 验证截图
```

## 隐私

- App 不申请网络权限，不收集、不上传任何数据。
- 选图通过系统文件选择器完成，原图只保存在 App 私有目录，用于下次打开恢复。
- 下屏临时图只放在 App 缓存目录，5 分钟后删除。
- 无障碍服务只监听 `com.android.wallpapercropper`，只用于点击“仅底部屏幕”。

## 发布到 GitHub

### 需要准备

1. GitHub 账号
2. 一个**空仓库**（不要勾选初始化 README / LICENSE / .gitignore）
3. 本机完成一次 Git 认证：
   - 推荐 `gh auth login`，或
   - HTTPS + Personal Access Token（`repo` 权限），或
   - SSH key

### 推送

```bash
git branch -M main
git remote add origin https://github.com/<你的用户名>/<仓库名>.git
git push -u origin main
```

如果仓库地址是 SSH：

```bash
git remote add origin git@github.com:<你的用户名>/<仓库名>.git
```

### 发布 APK

- 不要把 `build/`、`toolchain/`、`debug.keystore` 提交进仓库（已在 `.gitignore`）。
- 在 GitHub 的 **Releases** 里新建 tag，例如 `v1.2.0`，把 `build/DuoWallpaper.apk` 作为附件上传。
- 当前 APK 是 **debug 签名**，适合个人安装/测试；如果要长期公开发布，建议生成独立的 release keystore，并安全保管，不要提交：

```bash
keytool -genkeypair -keystore release.keystore -alias release \
  -keyalg RSA -keysize 2048 -validity 10000
apksigner sign --ks release.keystore --out DuoWallpaper-release.apk \
  build/app-aligned.apk
```

### 公开仓库前检查

- `LICENSE`：已添加 MIT
- `README.md`：已包含功能、限制、构建方式
- `docs/`：截图应使用无版权/无个人信息的测试图
- 版本号：`AndroidManifest.xml` 已设置 `versionCode=3` / `versionName=1.2.0`
- 不提交签名文件、token、个人照片

## License

MIT，见 [LICENSE](LICENSE)。
