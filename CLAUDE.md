# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 项目是什么

「厨神宝典 | Chef's Codex」（mod id `cookbook`）：Minecraft **Forge 1.20.1**（Forge 47.x，Java 17，official 映射）的**纯客户端**模组。按 `K` 或背包里的按钮打开一本书，列出游戏里所有能吃的东西，标记没见过 / 拿到过 / 吃过，并显示做法、原材料和原材料的来源。

## 常用命令

```bash
./gradlew build                 # 编译 + 测试 + 重混淆，产物在 build/libs/cook-book-forge-1.20.1-<版本>.jar
./gradlew test                  # 只跑 JUnit 5 单元测试
./gradlew test --tests 'com.xiaofeiwu.cookbook.PinyinTest'              # 单个测试类
./gradlew test --tests 'com.xiaofeiwu.cookbook.PinyinTest.某个方法名'    # 单个测试方法
./gradlew runClient             # 启动带本模组的开发客户端（工作目录 run/）
```

- `gradle.properties` 里 `org.gradle.java.home` 写死为 Homebrew 的 openjdk@17 路径，并关闭了 Gradle daemon（每次启动都较慢）。
- 没有配置 lint / 格式化工具。
- `gradle.properties` 被 Gradle 按 ISO-8859-1 读取：`mod_name`、`mod_description` 里的中文必须写成 `\uXXXX` 转义，否则模组列表里会乱码。

## 架构

所有代码在单个包 `com.xiaofeiwu.cookbook`，除 `CookBookMod`、`CookBookConfig`、`CookBookScreen` 外都是包私有的 `final` 工具类。

### 纯客户端这个约束

模组不注册任何物品、方块、网络包或服务端逻辑，`mods.toml` 里是 `displayTest="IGNORE_SERVER_VERSION"`，装不装都能进任意服务器。因此所有数据只有两个来源，新功能也必须守住这一点：

- **配方**：服务器同步给客户端的 `RecipeManager`。
- **进度**：原版统计（使用 / 合成 / 拾取次数），通过 `ServerboundClientCommandPacket` 向服务器请求。`FoodStatus` 完全由这三个数字推出，所以老存档也准确，模组自己不存进度。

模组自己写盘的只有：客户端配置（按键提示是否已显示、是否隐藏生食、浏览历史）、`config/cookbook-progress.json`（每个世界/服务器已经弹过哪些里程碑提示），以及两条调试命令的输出。

### 数据流

`CookBookScreen`（约 1500 行，整本书的界面和交互都在这里）从下面几层取数据：

- `FoodCatalog`：遍历物品注册表找出可食用物品（蛋糕是方块，单独加入），算出每个食物的分类、拼音键和状态。`listed(hideRaw)` 默认只保留"需要制作"的食物。
- `RecipeIndex`：把 `RecipeManager` 建成"成品 → 配方"和"原料 → 能做什么"两张索引，按 `RecipeManager` 实例缓存，换世界时自动重建。配方类读不出原料的模组工作台，由 `cookbook_recipes/*.json` 补充。
- `SourceTable`：不能合成的东西从哪来。条目是 `"类型"` 或 `"类型:参数"` 字符串（`mob`、`harvest`、`trade`、`chest`、`biomes`、`catch`、`cp`、`note`…），在 `describe()` 里翻译成文字。以 `craft` 开头的条目表示"手工制作但没有常规配方"；其余任何条目都表示这是原材料，原料展开到此为止。
- `CategoryTable`、`RecipeStations`、`PinyinTable`：分类的手工覆盖、配方类型对应的厨具方块、汉字读音表。

这些表都是懒加载的静态缓存，在 `ClientSetup` 注册的资源重载监听器里统一清空。**新增一张带缓存的表时，要在那里加上对应的 `clear()`。**

### 可测试的纯逻辑

`FoodChain<K>`、`RawExpander<K>`、`Pinyin`、`Milestones`、`FoodCategory`、`FoodStatus` 不引用任何 Minecraft 类（前两个对键类型泛型，通过 `Graph` 接口接入游戏数据）。`src/test` 里的单元测试只覆盖这些类，直接用普通 JUnit 跑，不启动游戏。算法逻辑应继续放在这类纯逻辑类里；碰到 Minecraft 类的代码只能进游戏验证。

### 数据文件与生成脚本

数据在 `src/main/resources/assets/cookbook/` 下，运行时用 `listResources` 读取**所有命名空间**下的同名目录，所以别的模组或资源包可以往里追加：

| 目录 | 内容 |
|---|---|
| `cookbook_sources/` | 原材料来源表（多个文件合并） |
| `cookbook_recipes/` | 游戏读不出原料的工作台配方 |
| `cookbook_categories/` | 食物分类的手工覆盖 |
| `cookbook_stations/` | 配方类型 → 厨具方块 |
| `pinyin.json` | 汉字 → 无声调拼音（ü 写作 v） |

其中很多文件是 `tools/` 下的 Python 脚本生成的，**改生成结果前先确认是不是该改脚本**：

- `gen_pack_data.py <整合包版本目录>`：读整合包的 `mods/` 和 `kubejs/`，生成 `cookbook_sources/pack.json`、`cookbook_sources/vanilla_chests.json`、`cookbook_recipes/pack.json`。
- `gen_starcatcher.py <整合包版本目录>`：生成 `cookbook_sources/starcatcher.json`。
- `gen_vanilla_biomes.py`：经 `vanilla_data.py` 读 ForgeGradle 缓存里的原版 jar，生成 `cookbook_sources/vanilla_biomes.json`。
- `gen_pinyin.py [名称列表.json]`：需要 `pypinyin`，生成 `pinyin.json`。

`cookbook_sources/vanilla.json` 和 `mods_notes.json` 是手写的。`pack.json` 系列针对的是某一个具体整合包，仓库里没有这个整合包本身。

### 调试命令（客户端命令，进入世界后可用）

- `/cookbook dump`：把书看到的所有食物、哪些被列出及原因、各配方类型的统计写到游戏目录的 `cookbook-dump.txt`，用来查某个模组的食物为什么没出现。
- `/cookbook export`：把所有食物的做法、厨具和原料来源按当前游戏语言写到 `cookbook-export.txt`。

### 文本

界面文字都走 `assets/cookbook/lang/zh_cn.json` 和 `en_us.json`，两个文件要同步增删。代码注释和 Javadoc 用英文。
