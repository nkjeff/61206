# 黑白蓝牙便签

一个轻量、离线优先的 Android 笔记应用。纯黑背景、纯白文字，不依赖云服务或网络。

## 功能

- 新建、编辑、删除笔记，自动保存在本机。
- 使用经典蓝牙 RFCOMM 在两台已配对手机之间点对点同步。
- 同步新增、修改和删除记录；相同笔记发生冲突时，以更新时间和设备标识进行确定性合并。
- 不需要账号、Wi-Fi、互联网权限或第三方 SDK。
- Android 6.0+，面向 Android 15（API 35）；APK 为通用 Android 包，可安装在 ARM64-v8a 设备上。

## 两台手机如何同步

1. 两台手机先在系统「设置 → 蓝牙」中互相配对。
2. 两台手机都安装并打开本应用。
3. 手机 A 点击「等待连接」。
4. 手机 B 点击「连接设备」，选择手机 A。
5. 连接成功后，双方笔记会自动合并到两台手机。

同步时请保持应用在前台，并确保蓝牙已开启。删除记录会以隐藏的删除标记参与同步，避免已删除笔记在另一台手机上复活。

## 下载 APK

每次推送到 main 分支后，GitHub Actions 会自动构建 APK：
- 在仓库的 **Releases** 页面下载最新的「黑白蓝牙便签」构建包中的 `app-debug.apk`。
- 也可以进入 **Actions → Build Android APK → 对应运行记录 → Artifacts** 下载构建产物。

Debug APK 已由 Android Gradle Plugin 自动使用调试证书签名，可直接安装。Android 可能要求允许浏览器或文件管理器安装未知来源应用。

## 本地构建

项目没有第三方库，使用 JDK 17、Gradle 8.9、Android SDK Platform 35 和 Build Tools 35.0.0：

```bash
gradle assembleDebug
```

APK 输出位置：`app/build/outputs/apk/debug/app-debug.apk`。

## 权限与隐私

应用只请求 Android 12+ 的「附近设备 / 蓝牙连接」权限（`BLUETOOTH_CONNECT`），用于读取已配对设备并建立蓝牙连接。不扫描附近设备，不请求定位、网络或存储权限。笔记只存放在应用私有目录和用户主动连接的蓝牙对端。
