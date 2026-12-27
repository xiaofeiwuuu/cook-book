# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 项目是什么

「厨神宝典 | Chef's Codex」（mod id `cookbook`）：Minecraft **Forge 1.20.1**（Forge 47.x，Java 17，official 映射）模组。按 `K` 或背包里的按钮打开一本书，列出游戏里所有能吃的东西，标记没见过 / 拿到过 / 吃过，并显示做法、原材料和原材料的来源。**只需要装在客户端**，进任何服务器都能用。仓库里还有第二个模组「厨神宝典 · 奖品」（mod id `cookbook_rewards`，源码在 `src/rewards`）：达成成就后在书里领能摆出来的奖品（真正的方块），它是可选的，要用就**客户端和服务端都装**，并且两边都要有书本体。

## 常用命令

```bash
./gradlew build                 # 编译 + 测试 + 重混淆，产物在 build/libs/（四个文件，见下）
./gradlew test                  # 只跑 JUnit 5 单元测试
./gradlew test --tests 'com.xiaofeiwu.cookbook.PinyinTest'              # 单个测试类
./gradlew test --tests 'com.xiaofeiwu.cookbook.PinyinTest.某个方法名'    # 单个测试方法
./gradlew runClient             # 启动带两个模组的开发客户端（工作目录 run/）
./gradlew runClient -PbookOnly  # 只带书、不带奖品模组，用来确认书单独能用
./gradlew runServer             # 专用服务器，两个模组都在（需要 run/eula.txt）
```

- 编译用 Java 17 工具链（Gradle 自动找），Gradle 本身用系统默认的 Java 跑即可；`gradle.properties` 关闭了 Gradle daemon，所以每次启动都较慢。
- 没有配置 lint / 格式化工具。
- `gradle.properties` 被 Gradle 按 ISO-8859-1 读取：`mod_name`、`mod_description` 里的中文必须写成 `\uXXXX` 转义，否则模组列表里会乱码。

`build` 出四个产物：书按"模组本体"和"整合包数据"拆成三个，奖品是另一个模组：

| 文件 | 内容 | 用途 |
|---|---|---|
| `cook-book-forge-1.20.1-<版本>.jar` | 模组 + 原版数据 | 通用，装在任何整合包里 |
| `cook-book-pack-data-1.20.1-<版本>.zip` | 整合包数据，资源包形式 | 配合上面的 jar，放进 `resourcepacks/` 并启用 |
| `cook-book-forge-1.20.1-<版本>-with-pack-data.jar` | 模组 + 原版数据 + 整合包数据 | 给那个整合包自己用，一个文件搞定 |
| `cook-book-rewards-forge-1.20.1-<版本>.jar` | 奖品模组（`cookbook_rewards`） | 可选；客户端和服务端都装，和上面任意一个书的 jar 一起 |

## 架构

书的代码都在单个包 `com.xiaofeiwu.cookbook`，除 `CookBookMod`、`CookBookConfig`、`CookBookScreen` 和给奖品模组用的 `Prizes`、`RewardPlan` 外都是包私有的 `final` 类。奖品模组在 `com.xiaofeiwu.cookbook.rewards`。

### 两个模组：书只在客户端，奖品两边都装

- **书**（`src/main`，包 `com.xiaofeiwu.cookbook`，mod id `cookbook`）：纯客户端，`mods.toml` 写着 `displayTest="IGNORE_SERVER_VERSION"`，不注册任何方块、物品或网络频道，**也不能加**，否则没装它的服务器就进不去了。
- **奖品**（`src/rewards`，包 `com.xiaofeiwu.cookbook.rewards`，mod id `cookbook_rewards`）：注册方块和旗帜图案，所以服务端也要装；它依赖书（服务端也要放书的 jar，书在服务端什么都不做）。是 Gradle 里的另一个 source set，编译时能看到书的类。

两者只通过书里的 `Prizes` 对接：奖品模组在客户端启动时调 `Prizes.install(...)` 交给书一个 `Prizes.Giver`（图标、已领取的列表、发起领取、这个服务器有没有装奖品）。书里凡是和奖品有关的地方都先问 `Prizes.on()`：没装奖品模组，或者进的服务器没装，就没有「陈列」标签，成就弹窗也不提奖品。**书的代码不能引用 `rewards` 包里的类**；奖品模组能用的只有书里公开的 `Prizes` 和 `RewardPlan`。两个 jar 不能有同名的包（Forge 会拒绝加载）。

奖品模组里两边都会加载的类是 `RewardsMod`、`Rewards`、`RewardNet`、`TrophyBlock`、`TrophyBlockEntity`，**它们不能引用任何客户端类**（专用服务器上没有 `net.minecraft.client`）；客户端的东西在 `RewardsClient`、`TrophyRenderer`。书这边 `CookBookMod`、`Prizes`、`RewardPlan` 也会在服务端加载。改了这些类之后用 `./gradlew runServer` 确认专用服务器还能启动。

书本身不需要服务端配合，它的数据只有三个来源，新功能也要守住这一点：

- **配方**：服务器同步给客户端的 `RecipeManager`。
- **进度**：原版统计（使用 / 合成 / 拾取次数），通过 `ServerboundClientCommandPacket` 向服务器请求。`FoodStatus` 完全由这三个数字推出，所以老存档也准确，模组自己不存进度。
- **世界自己的数据**（战利品表、村民交易、群系生成、配方文件）：服务器不会把这些发给客户端，但只要世界是本机在跑（单人，或自己开房让别人进来），服务器就在同一个进程里，`WorldScan` 直接读它。读不到的时候（连别人的服务器）用上次读到并存下来的那份。见下面"自动学习"。

客户端自己写盘的只有：客户端配置（按键提示是否已显示、是否隐藏生食、同名是否合并、是否显示心愿单悬浮窗、浏览历史）、`config/cookbook-progress.json`（每个世界/服务器已经弹过哪些里程碑和收集提示）、`config/cookbook-journal.json`（每个世界的记录本，见下）、`config/cookbook-learned.json`（自动学到的数据），以及调试命令的输出和进度卡截图。

统计补不上的东西记在记录本里（`Journal`，由 `Progress` 读写）：在背包里见过的食物（统计不记从箱子拿的和交易来的，所以"拿到过"要靠它补）、每种食物第一次吃到的时间、心愿单。`Progress` 每秒看一次背包，顺便给"能做"提供背包里有什么。蛋糕是按"吃蛋糕片"这项原版统计算吃过的。

### 数据流

界面布局：书的左边缘是类别书签（空的类别不显示，宽度按当前语言最长的类别名算），右边缘是厨具书签（按能做的菜数从多到少，放不下的用滚轮翻），顶部是浏览历史。整本书按窗口大小放大（`zoom`）：所有坐标都是在一块虚拟的小屏幕上排的，绘制时整体缩放，所以**鼠标坐标要先除以 `zoom`，裁剪区域用 `scissor()`，提示框用 `tip()`**，不要直接调 `g.enableScissor` 和 `g.renderComponentTooltip`。

左页筛选是 全部 / 没吃过 / 吃过 / 能做 / 食材。「能做」列出背包材料够做、或只差一两样且手里至少有一半材料的没吃过的菜（`Larder`，只看最后一步的配方，不管有没有厨具）。左上角的排序菜单可以按难度（`Difficulty`：制作步数、原料种数、稀有原料数折成一到五星）、恢复的饥饿值或饱和度排，各有两个方向。右页角上四个标签：陈列（奖品，见下面"奖品"）、食物链、成就（下一个目标 + 按类别 / 厨具 / 模组的分套收集 `FoodSets` + 全部里程碑）、我的（进度卡、心愿单、最近尝到的、吃得最多的、两个开关）。菜品页上的「追踪这道菜」按钮（和名字右边的星星是同一个开关，代码里叫 wish）把它加进追踪，成就页每一套收集左边的星星追踪这一套（一次只能追踪一套，记在 `Journal.tracked`，置顶在成就页最上面）；`WishHud` 在游戏画面右侧显示追踪的那一套的进度和最接近能做的几道菜，以及追踪的每道菜还缺的材料。书关闭时记下当时的位置（`CookBookScreen.View`：页面、筛选、类别、厨具、搜索、翻到第几页），在同一个世界里再打开时回到那里；手里新拿了一种食物时仍然先开那种食物的页。这些要算一阵的东西（差几样、难度、分套）都缓存在 `DishFacts` 里。工作台配方旁边的加号由 `Crafter` 负责（摆法在纯逻辑类 `CraftPlan` 里）：它只模拟玩家自己点格子，不需要服务端配合。放得进背包 2×2 合成格的直接做出来；放不进的打开伸手够得着的工作台并摆好材料，附近没有就等玩家自己打开工作台时再摆。身上带着 Refined Storage 的无线合成终端时改为打开终端，并用反射发送那个模组自己的配方转移消息（`GridTransferMessage`），材料从存储网络里取；没装那个模组时这段代码不会碰到它的类。右页上能点的行用 `s.action()` 登记。做的菜不到 3 道的厨具不占右侧书签。

界面分成几个文件：`CookBookScreen` 负责布局、绘制和输入（仍有一千三百多行）；`BookRows` 是右页的各种行组件；`BookPages` 把一个物品的配方和来源拼成要画的行；`BookPanels` 拼成就页和「我的」页的行，需要书配合的事通过 `BookPanels.Host` 回调；`BookZones` 记录右页这一帧里哪些地方能点、能复制、有提示，点击和悬停只问它；`BookChain` 是食物链模式的数据；`BookHistory` 是顶部的浏览历史。它们从下面几层取数据：

- `FoodCatalog`：遍历物品注册表找出可食用物品（蛋糕是方块，单独加入），算出每个食物的分类、拼音键和状态。它把可食用物品分成两类：
  - **菜品**（`listed(true)`，书里计数、算成就的就是这些）：有配方或手工制作，**并且**不是直接从世界里拿到的。
  - **食材**（`ingredients()`，界面上单独一个标签页，不计数）：其余的，比如生肉、苹果。判断依据是 `SourceTable.foundInNature()`：有怪物掉落、收获、钓鱼这类来源就算食材，哪怕某个配方也能产出它（屠宰案板产出生牛肉）；箱子、交易不算，因为面包也在箱子里。
  - **同名合并**：名字相同的食物（绿茶和它的加长、加强版，或者五个模组各自的巧克力冰淇淋）在列表里只占一格，由 `SameName` 分组，任何一个吃过就算吃过；页面顶部有一行图标用来切换具体是哪一个。`all()` 仍然是每个物品一条，导出和调试用它。
  这些列表都有缓存：成就检查每吃一口就会调用一次，不能每次重扫注册表。
- `RecipeIndex`：把 `RecipeManager` 建成"成品 → 配方"和"原料 → 能做什么"两张索引，按 `RecipeManager` 实例缓存，换世界时自动重建。配方类读不出原料的模组工作台，由 `cookbook_recipes/*.json` 补充。
- `SourceTable`：不能合成的东西从哪来。底子是 `WorldScan` 自动学到的，手写的表（`cookbook_sources/*.json`）盖在上面：表里有的物品以表为准。条目是 `"类型"` 或 `"类型:参数"` 字符串（`mob`、`harvest`、`trade`、`chest`、`biomes`、`catch`、`cp`、`note`…），在 `describe()` 里翻译成文字。以 `craft` 开头的条目表示"手工制作但没有常规配方"；其余任何条目都表示这是原材料，原料展开到此为止。手工制作的条目对应哪个厨具写在 `SourceTable.HAND_STATIONS` 里，没写的（如"用刀切开"这类 `craftnote`）不归任何厨具。
- 食物分类（`FoodCategory`）：先查手工表 `cookbook_categories/*.json`，表里没有的按名字自动分。中文名看最靠后的那个词（"鱼汤"是汤，"牛肉面"是面），没有中文名的看物品 id 里的英文单词，再不行看游戏自己的标记（肉、鱼、喝的动画）。在整合包的 3713 道菜上，自动分类和手工表有 85% 一致，所以手工表更准，自动分类用来兜住表里没有的新食物。类别的显示名在语言文件的 `category.cookbook.*` 里。
- `CategoryTable`、`RecipeStations`、`PinyinTable`：分类的手工覆盖、配方类型对应的厨具方块、汉字读音表。厨具名没有表也能得到：`RecipeIndex.stationItem()` 取配方自己报的"代表图标"（`Recipe.getToastSymbol()`，模组一般设成自己的锅或案板）。

### 奖品（书里的 `RewardPlan` → `Prizes` → 奖品模组的 `RewardNet` → `Rewards`）

每个成就对应一件奖品，按"厨艺大赛"的样子来，规则在纯逻辑类 `RewardPlan` 里：

- 吃过多少种（不到 50）→ **奖状**（`certificate`）：写着"某某：品尝菜肴 N 种，荣获「美食家」，特发此状，以资鼓励"，称号（`rank` 1–6：美食新秀 … 食神）随数量升级。
- 吃过 50 种以上 → **奖杯**（`cup_copper` / `cup_silver` / `cup_gold`，厨神大奖铜 / 银 / 金奖）；吃遍全书 → `cup_chef`（厨神大奖 · 第一名）。
- 做过或拿到过多少种 → **锦旗**（`pennant`）：两行金色大字的称号（`praise` 1–5：初露锋芒 … 一代厨神），做得越多称号越高。模型比方块大：宽 2 格、高 3 格，放下的那一格在正中间（碰撞箱仍是那一格，所以 `TrophyBlockEntity.getRenderBoundingBox` 放大了）。
- 集齐一套（类别 / 厨具 / 模组）→ **玻璃罩**（`cloche`）：罩着这一套的招牌菜，也就是其中最难做的那道（`RewardPlan.showpiece`，按 `Difficulty` 的分数）。
- 另有四面旗帜（原版旗帜加自己的图案，带织布机用的图案物品）。

服务端不知道书里列了哪些菜，所以**哪些成就达成由客户端说了算**：书的「陈列」页（`BookPanels.cabinet`，行组件 `ShelfRow`）列出全部奖品，点一下经 `Prizes.claim` 发 `RewardNet.Claim`（奖品 id、要刻的字、要展示的食物）。服务端只做它能做的检查：id 合法（`RewardPlan.parse`）、每个玩家每件只发一次（记在玩家的 `PlayerPersisted` 数据里，死亡不丢）、带数字的奖状和奖杯要求统计里确实吃过那么多种、玻璃罩里的必须是玩家吃过的食物。然后把已领取的列表发回客户端。刻的字是客户端按自己的语言传过去的普通字符串，存在方块实体里（`Title`、`Line`、`Owner`、`Date`、`Items`），挖下来时由战利品表原样带回物品。

世界里的字（奖状、锦旗）和玻璃罩里转动的食物由 `TrophyRenderer` 画（客户端）；称号这些文字在语言文件的 `reward.cookbook.*` 里：书的陈列页用的在书的语言文件里，方块名、旗帜名和写在奖状锦旗上的固定句子在奖品模组自己的 `assets/cookbook_rewards/lang` 里。方块模型、贴图、战利品表、标签都是 `tools/gen_rewards_art.py` 生成的（用到 `tools/art_lib.py`，需要 Pillow）；**改这些资源时改脚本再重新生成**，不要手改生成结果。

### 自动学习（`WorldScan` → `Learned`）

目标是**不需要任何人为某个整合包维护表**。进入本机运行的世界时（`ClientEvents.loggedIn`），`WorldScan.start()` 读：

- 所有战利品表（序列化成 JSON 再遍历）和 Forge 战利品修改器 → 怪物掉落、方块掉落、箱子、钓鱼；
- 每种箱子实际开 16 次 → 脚本（LootJS 等）在开箱时才加进去的东西；
- 村民和流浪商人的交易（造一个不进世界的村民逐条询问）；
- 每个群系的地物放置哪些方块 → 野生作物分布的群系；
- 游戏列不出原料的配方（`getIngredients()` 为空）的原始 JSON → 原料和产物；Crock Pot 的条件。

大部分在后台线程做；问村民和开箱子必须在服务器线程，每 tick 只占 5 毫秒，总预算 4 秒，含藏宝图的箱子不开（会触发全图找建筑）。结果是一个 `Learned`（来源行 + 配方，格式和手写表相同），装进内存并写到 `config/cookbook-learned.json`。整合包作者可以把这个文件随包分发，玩家就不用先进一次单人。

"读到的东西里哪些值得写在页面上"的规则全在纯逻辑类 `LearnRules` 里（有测试）：能合成的东西不说"在箱子里 / 找村民买"；方块自己是手工合成的、且不是用掉落物合成的，不算来源（奶酪轮掉奶酪片）；箱子只在没有更好的来源时才写；海底和洞穴群系在有陆地群系时略去。原版物品只学"哪些箱子里有"，其余以手写的 `vanilla.json` 为准。

学不到的：写死在模组代码里的互动（用刀切蛋糕得到切片）、自成体系的模组（Starcatcher 的钓鱼条件）。这类仍可以用手写表补，但不是必需的。

这些表和 `FoodCatalog` 的列表都是懒加载的静态缓存，在 `ClientSetup` 注册的资源重载监听器里统一清空；依赖配方的缓存另外用 `RecipeIndex.version()` 判断是否过期。**新增一张带缓存的表时，要在那里加上对应的 `clear()`。**

### 可测试的纯逻辑

`FoodChain<K>`、`RawExpander<K>`、`Stations<K>`、`Pinyin`、`FoodSearch`、`Milestones`、`FoodCategory`、`FoodStatus`、`TableCheck`、`SameName`、`LearnRules`、`Learned`、`Journal`、`Larder`、`FoodSets`、`Difficulty`、`CraftPlan`、`RewardPlan` 不引用任何 Minecraft 类（带 `<K>` 的对键类型泛型，游戏数据通过接口或函数传进去）。`src/test` 里的单元测试只覆盖这些类，直接用普通 JUnit 跑，不启动游戏。算法逻辑应继续放在这类纯逻辑类里；碰到 Minecraft 类的代码只能进游戏验证。

### 数据文件与生成脚本

这些表现在都是**可选的补充**：模组本体靠自动学习就能说出模组食物的做法和来源，表只用来说得更好（手写备注、整合包自己给建筑起的名字、分类纠错）。

数据分两处，目录结构相同（`assets/cookbook/...`），运行时用 `listResources` 读取**所有命名空间**下的同名目录并合并，所以资源包或别的模组也可以往里追加：

- `src/main/resources/`：模组本体，只放对原版成立的数据，**不能出现中文句子**（界面文字全部走语言文件）。
- `src/pack/resources/`：针对整合包「香草纪元：食旅纪行」的数据，里面的备注和箱子名直接是中文。仓库里没有这个整合包本身。

| 目录 | 内容 | 本体 | 整合包 |
|---|---|---|---|
| `cookbook_sources/` | 原材料来源表 | `vanilla.json`（手写）、`vanilla_biomes.json` | `pack.json`、`vanilla_chests.json`、`starcatcher.json`、`mods_notes.json`（手写） |
| `cookbook_recipes/` | 游戏读不出原料的工作台配方 | — | `pack.json` |
| `cookbook_categories/` | 食物分类的手工覆盖 | `vanilla.json` | `pack.json` |
| `cookbook_stations/` | 配方类型 → 厨具方块 | `mods.json` | — |
| `pinyin.json` | 汉字 → 无声调拼音（ü 写作 v） | ✓ | — |

没标"手写"的大多是 `tools/` 下的 Python 脚本生成的，**改生成结果前先确认是不是该改脚本**：

- `gen_pack_data.py <整合包版本目录>`：读整合包的 `mods/` 和 `kubejs/`，生成整合包那边的 `cookbook_sources/pack.json`、`vanilla_chests.json` 和 `cookbook_recipes/pack.json`。
- `gen_starcatcher.py <整合包版本目录>`：生成 `starcatcher.json`。
- `gen_vanilla_biomes.py`：经 `vanilla_data.py` 读 ForgeGradle 缓存里的原版 jar，生成本体的 `vanilla_biomes.json`。
- `gen_pinyin.py [名称列表.json]`：需要 `pypinyin`，生成 `pinyin.json`。
- `gen_rewards_art.py`：需要 Pillow，生成奖品的贴图、模型、方块状态、战利品表和标签（写到 `src/rewards/resources` 下的 `assets/cookbook_rewards/{blockstates,models,textures}` 和 `data/`）。

### 调试命令（客户端命令，进入世界后可用）

- `/cookbook dump`：把书看到的所有食物、哪些被列出及原因、各配方类型的统计写到游戏目录的 `cookbook-dump.txt`，用来查某个模组的食物为什么没出现。末尾两节报告数据表和游戏对不上的地方：表里有而游戏里没有的物品（标 `STALE` 的是模组还在但物品没了，说明表过期了），以及书里说不出来源的原材料。最后一节是自动学习的情况：这次读世界的耗时和数量、正在用的数据是不是用现在这套模组读的。
- `/cookbook learn`：重新读一次世界。进世界时会自动读，这条命令用于改了整合包脚本并 `/reload` 之后。
- `/cookbook export`：把所有食物的做法、厨具和原料来源按当前游戏语言写到 `cookbook-export.txt`。

### 文本

界面文字都走 `assets/cookbook/lang/zh_cn.json` 和 `en_us.json`，两个文件要同步增删。奖品模组的在 `src/rewards/resources/assets/cookbook_rewards/lang` 下，同样两个文件同步。代码注释和 Javadoc 用英文。
