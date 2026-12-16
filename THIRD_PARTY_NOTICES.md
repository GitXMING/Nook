# 第三方组件与素材

Nook 的项目许可证见 [LICENSE](LICENSE)。下列第三方组件保留各自的版权和许可。

## 源码中随附的文件

[Gradle Wrapper 8.7](https://docs.gradle.org/8.7/userguide/gradle_wrapper.html) 用于构建 Android 应用，适用 [Apache License 2.0](LICENSES/Apache-2.0.txt)。`android/gradlew` 和 `android/gradlew.bat` 保留上游版权声明，`android/gradle/wrapper/gradle-wrapper.jar` 内含 `META-INF/LICENSE`。可按 [Gradle 官方校验值](https://gradle.org/release-checksums/#8.7) 核对 JAR 与发行包。

## 构建依赖

| 组件 | 直接依赖的许可 | 项目引用 |
| --- | --- | --- |
| AndroidX、Jetpack Compose、Kotlin、Coroutines、OkHttp | [Apache-2.0](LICENSES/Apache-2.0.txt) | [Android 构建配置](android/app/build.gradle.kts) |
| Avalonia.Desktop、Avalonia.Themes.Fluent | [MIT](https://www.nuget.org/packages/Avalonia.Desktop/12.2.1) | [桌面入口](host/Nook.Desktop/Nook.Desktop.csproj) |
| Haukcode.Mdns | [MIT](https://www.nuget.org/packages/Haukcode.Mdns/1.1.24) | [主机核心](host/Nook.Core/Nook.Core.csproj) |

分发二进制文件时，需根据实际打包内容核对依赖、原生库和运行时随附的版权与许可声明。Magpie 是可选的本地数据源，Nook 不包含 Magpie 程序。

## 素材

[暗夜](docs/images/nook-midnight.png)和[暮色](docs/images/nook-twilight.png)为项目设计参考图。参考图与[暮色背景](android/app/src/main/res/drawable-nodpi/nook_twilight.png)使用 OpenAI 图像生成工具制作。参考图上的读数为示例。
