# eink-lib —— E-Ink Compose 模块独立演进线

`:modules:eink`（E-Ink 墨水屏 Compose 阅读模块）与 `:modules:eink-designsystem`
（E-Ink 设计系统：独立库模块，只依赖 Compose / activity-compose / 协程）的
独立仓库形态，归档于 EssentialReader 的 `eink/lib` 分支（孤儿分支：树内只有
这两个模块工程，演进历史与宿主 app 解耦）。功能演进在独立 git worktree 中进行。

## 集成方式（二选一）

**方式一 · git 子模块（源码嵌入）**：宿主以子模块引用本分支，走源码
嵌入路径——

```bash
git submodule add -b eink/lib https://github.com/Mupceet/EssentialReader.git modules/eink
```

settings 须同时挂两个模块（子模块落在 `modules/eink` 时，设计系统模块在
其下的 `modules/eink/modules/eink-designsystem`）：

```groovy
include ':modules:eink'                    // 子模块根，默认 projectDir
include ':modules:eink-designsystem'
project(':modules:eink-designsystem').projectDir = file('modules/eink/modules/eink-designsystem')
```

宿主侧接线与手工复制模块树完全一致（settings 挂载 einkLibs、根目录
提供插件别名、AGP < 9 时步骤 3b），完整流程见
`modules/eink/src/main/java/io/legado/app/eink/contract/EINK-PORTING.md`
§2；md3/port/eink 分支即此形态。升级 = 在宿主内推进子模块指针
（`git submodule update --remote modules/eink`）后提交。

**方式二 · 二进制依赖**：在本工程执行发布，宿主直接依赖坐标——

```bash
./gradlew :modules:eink:publishReleasePublicationToMavenLocal \
           :modules:eink-designsystem:publishReleasePublicationToMavenLocal   # 或远程仓库，两个构件都发
```

宿主接入与注意事项（compose-runtime 自备、POM 网络怪癖、产物栈绑定）
见 EINK-PORTING.md §2A。`eink` 的 POM 以运行时域依赖引用
`io.legado.app.eink:eink-designsystem`（版本同步），两个构件须发到同一
仓库；宿主代码要在编译期直接使用 DS 类型时另加该坐标。

## 本地构建

```bash
./gradlew :modules:eink:compileDebugKotlin                    # 编译（含 DS 模块）
./gradlew :modules:eink:testDebugUnitTest                     # 运行时单测
./gradlew :modules:eink-designsystem:testDebugUnitTest        # DS 单测
./gradlew :modules:eink-designsystem:lintDebug                # DS lint（0 Error）
```

需要 `local.properties` 指向 Android SDK（`sdk.dir=...`）。

## 文档分工

| 文档 | 内容 |
|---|---|
| `modules/eink/.../contract/README.md` | 宿主接入面地图（端口总表、跨界类型、装配时序、能力裁剪方言） |
| `modules/eink/.../contract/EINK-PORTING.md` | 移植手册（消费门槛、嵌入/发布步骤、宿主差异、验证清单） |
| `modules/eink/gradle/libs.versions.toml` 头部 | 依赖版本语义、消费门槛依据、升档协议的**权威注释** |
| `modules/eink/build.gradle.kts` 版本注释 | 发版沿革与历史坐标 |
| `modules/eink-designsystem/docs/eink-design-system-spec-v2.0.md` | DS 规范（令牌、组件、交互条例；实现状态随各节标注） |
| `modules/eink-designsystem/docs/eink-design-system-v2-migration-plan.md` | DS v2 迁移计划 |
