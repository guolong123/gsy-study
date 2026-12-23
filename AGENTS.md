# 学一学 · 架构约定（务必遵守）

> 本文件是这个项目的**最高优先级开发约定**。
> 任何新增教学内容（课文、练习、测验、口语、复习…）都必须按这里的机制实现，
> **不允许**为了让模型"一次吐出一大坨 JSON"而绕过它。

---

## 一句话架构

**代码只提供「工具」和「渲染器」，教学内容全部由 Agent 通过工具调用现场生成。**

```
用户操作
   ↓
后台任务（静态 State，切后台不中断）
   ↓
Agent 循环  ── 用工具 ──► 工具（一次生成一个结构化块）
   ↑                              │
   └────── 工具返回结果 + remaining ┘
   ↓
组装成内容 JSON ──► 渲染器 ──► 原生界面
```

---

## 为什么是这个机制

早期做法是「一次调模型，让它输出整份教案/试卷」。结果是：

- 输出太长被 `max_tokens` 截断 → `Unterminated array`
- 某个字段漏了 → 整份作废
- 教法写死 → 词汇课、对话课、故事课产出同一个模子
- 想加新题型 → 得改提示词、改解析、改渲染，牵一发动全身

改成 Agent + 工具后：

| | 一次性生成 | Agent + 工具 |
|---|---|---|
| 输出长度 | 受 max_tokens 限制 | 每次只产出一个块，不受限 |
| 局部失败 | 整份作废 | 只影响那一个块 |
| 教法灵活度 | 写死 | Agent 自己决定顺序和详略 |
| 扩展新题型 | 改三处 | **加一个工具** |
| 进度反馈 | 只有转圈 | 能看到"正在出题·听单词×5" |

---

## 核心设计：一次工具调用 = 一屏

**工具不是业务功能，是"一整屏界面"。** 调用一次，屏幕上就出现完整的一屏。

```
add_word_screen(w)        → 一屏：词卡 + 跟读句 + 配图
add_choice_screen(...)    → 一屏：选择题
add_reading_screen(...)   → 一屏：短文 + 生词 + 题
```

Agent 不拼控件、不管顺序，只决定"这堂课排哪些屏、按什么顺序"。

### 工具清单（LessonAgent）

| 工具 | 参数 | 产出 |
|---|---|---|
| `add_word_screen` | `w, zh?, emoji?, sentence?` | 词卡 + 跟读句（句子没给就工具自己生成） |
| `add_text_screen` | `phase, title?, text?, emoji?, say?` | 纯文字屏 |
| `add_choice_screen` | `q, options[], answer` | 选择题屏 |
| `add_fill_screen` | `q, answer` | 填空题屏 |
| `add_reading_screen` | `title, text, new_words[], questions[]` | 阅读屏 |

控制类：`list_words` / `finish_lesson`

### 为什么这样设计

早期版本让 Agent 一个个调 `widget_word` / `widget_speak` 拼一屏，结果：

- 顺序乱（同样内容这次词卡在上、下次跟读在上）
- 混屏（cloud 的词卡配了 star 的句子）
- 重复（例句和跟读句同一句，显示两次）

**原因是"一屏"是多次调用拼出来的，中间任何一次出错都会歪。**

改成"一次调用一屏"后，工具内部保证：

1. 句子必须用上这个词（不满足就自己重写）
2. 词和句绑定，配图按句子生成，图和文不会错位
3. 一屏只有一个重点，结构固定

### 工具内部可以多步

`add_word_screen(w)` 拿到词以后，如果没给句子，会自己：

```
查词表拿释义 → 让模型写一句含这个词的句子 → 组装词卡 + 跟读句
```

配图和音频由后台预取阶段按「词 + 句」绑定生成。

### ChineseAgent（语文）

把一首古诗/一篇古文整理成 App 内容，同样是「一次调用产出一块」：

| 工具 | 产出 |
|---|---|
| `set_meta` | 标题、作者、朝代、类型 |
| `add_line` | 一行原文 + 拼音（**校验音节数必须等于字数**） |
| `set_translation` | 白话译文 |
| `add_note` | 一个字词注释 |
| `set_background` | 插图描述（后台生成水墨背景图） |
| `finish` | 完成 |

渲染：`PoemActivity` —— 拼音注音、朗读、背诵（遮字点击显示）、译文、注释、背景图。

### PaperAgent

试卷还在用题型工具（`add_listen_word` / `add_fill` / `add_reading`），
下一步同样改成"一次调用出一个题型分块"。

## 渲染器（JSON → 原生界面）

| 渲染器 | 处理的数据 | 支持的块 |
|---|---|---|
| `LessonView` | 每一屏的控件数组 | `title` `text` `word` `sentence` `target` `choice` `fill` `audio` `image` `article` |
| `QuizActivity` | 试卷的 `sections → parts → items` | 选择题 / 填空题 / 听力（带 🔊） |

**块类型白名单是硬约束**：未知类型会被丢弃，一屏里一个都没有时整屏不提交。
渲染层还会按固定权重排序（词卡在上、跟读在下），并去掉重复的例句。

---

## 新增一种屏的步骤

假设要加「**连线题屏**」：

### ① 定义这一屏长什么样

```json
{"type":"match","left":["cap","shoes"],"right":["帽子","鞋子"]}
```

### ② 写渲染器（LessonView）

```java
case "match":
    return matchBlock(a, b);   // 返回一个原生 View
```

渲染器不认识就返回 `null`，绝不能抛异常。

### ③ 加一个工具

```java
// dispatch
case "add_match_screen": return addMatchScreen(args);

// 工具：一次调用组装完整一屏
private String addMatchScreen(JSONObject a) throws Exception {
    JSONObject block = new JSONObject();
    block.put("type", "match");
    block.put("left", a.optJSONArray("left"));
    block.put("right", a.optJSONArray("right"));

    JSONArray show = new JSONArray();
    show.put(block);

    JSONObject screen = new JSONObject();
    screen.put("phase", "quiz");
    screen.put("say", a.optString("say", "Match them."));
    screen.put("show", show);
    screen.put("wait", "answer");
    steps.add(screen);
    return ok();
}

// schema
tools.put(fn("add_match_screen", "【一屏】连线题", required(...)));
```

**一个工具 = 一整屏。** 需要多步（造句子、配图、算答案）就在工具内部做，
不要让 Agent 分多次调用来拼。

### ④ 提示词里说清什么时候用

不是"有这个工具"，而是"教两组对应关系时用它"。

### ⑤ 白名单与校验

`LessonView` 和 `Lesson.valid` 的 `matches(...)` 里加上新类型。

### ⑥ 后台任务 + 日志

不用新写线程逻辑，Agent 循环已经处理，工具调用会自动进 `LessonLog`。

### ⑦ 降级

工具拿到的参数不合法时，**返回错误让模型重试**，不要静默丢弃——
静默丢弃会变成空白屏。

## 铁律（踩过的坑）

### 1. 一次工具调用 = 一屏

❌ 让 Agent 一个个调 `widget_word` / `widget_speak` 拼一屏
   —— 顺序会乱、内容会串、同一句会显示两次。

❌ 让 Agent 自己拼 `show` 数组
   —— 它没有变量概念，会重写一个 text 块。

✅ `add_word_screen(w)` —— 一次调用生成完整一屏，内部负责句子、配图、绑定关系。

### 2. 工具返回里必须带 `remaining`

不告诉模型还差什么，它做几步就 `finish` 了，剩下的靠模板补——就是
`This is my hard.` 这种句子的来源。

```json
{"ok":true,"index":5,"remaining":["rough","soft"]}
```

### 3. 一切并行

- 批之间并行（`ExecutorService`）
- 同一轮的多个 tool_call 并行
- 配图并行（3 并发）
- 共享集合用 `Collections.synchronizedSet` / `ConcurrentHashMap`

### 4. `max_tokens` 要给推理留足

`MiniMax-M3.1-Flash` 默认思考档位是 `max`，实测一次调用 2600 token 里
2300 是 reasoning，正文只剩 200。**结构化任务统一 `reasoning_effort: "low"`**，
`max_tokens` 不低于 4000。

### 5.1 工具调用的 arguments 必须是合法 JSON

模型偶尔会吐出截断/多引号的 `arguments`，原样塞回 `messages` 会被服务商
整个请求打回（`<400> function.arguments must be in JSON format`），
表现为「莫名其妙整轮失败」。

四个 Agent 统一走 `LessonAgent.cleanCalls()`：逐条校验，坏的换成 `{}`。
坏的调用会因缺少必填参数被工具拒绝，模型下一轮会重来。

### 5. 模型输出要能修，不能一拒了之

- `Api.stripThink()` —— 剥掉 ` thinking…</think>`
- `Api.repairJson()` —— 截断时补括号
- `Lesson.normalize()` —— 字段别名（`blocks`→`show`、`type`→`phase`、`word`→`w`）
- 单词 target 自动补成句子（`Lesson.sentenceAndZh`），**不整份作废**

### 6. 一屏一个重点

一屏 = 一个工具调用 = 一个重点。想教两个词就调两次 `add_word_screen`。

工具内部还要自保：`add_word_screen` 会检查句子是否真的用上了这个词，
不满足就自己重写——这样词卡和跟读句永远不会错位。

### 7. 后台任务不许绑在 Activity 上

`LessonJob` / `PaperJob` 都是静态 State + 独立线程 + ApplicationContext。
页面只是观察者：`onResume` 重新接上状态。切后台、转屏都不中断。

### 8. 所有失败都要能查

`LessonLog` 记录每次 Agent 运行的逐条工具调用（名称、参数、耗时、错误）。
入口：**设置 → 全局设置 → 备课记录**。

新功能也必须接进去，否则出问题只能猜。

---

## 服务商抽象

上层永远只调 `Api.xxx()`，不直接碰 HTTP。`Api` 内部按 `Providers.current()` 分发：

```
Api.chatJson / rawChat / chatText / visionJson
Api.image / tts / asr
        ↓
Providers.current()  →  MiniMaxProvider    文本 读图 生图 TTS ASR
                     →  DashScopeProvider  文本 读图 生图 TTS ASR
```

两家都是全能力，Key 各自独立保存（`key_minimax` / `key_dashscope`），切换不丢。

百炼的接口差异都在 Provider 内部吸收：

| 能力 | 百炼的差异 |
|---|---|
| 生图 | `qwen-image-2.1-turbo` **同步**返回，一次请求拿图（实测 3.2 秒 / 0.10 元/张） |
| TTS | 返回的是**音频 URL**，要再下载一次二进制 |
| ASR | base64 放进 `multimodal-generation`，从 `output.choices[0].message.content` 取文本 |

百炼模型按实测价格选定：

| 用途 | 模型 | 价格 |
|---|---|---|
| 文本 | `qwen-flash` | 0.15 / 1.5 元每百万 token |
| 读图 | `qwen3.8-flash` | 0.8 / 2.7（qwen-flash 不支持视觉）|
| 生图 | `qwen-image-2.1-turbo` | 0.10 元/张 |
| TTS | `qwen-audio-3.1-tts-flash` | 按字符 |
| ASR | `qwen3-asr-flash` | 0.00022 元/秒 |

生图模型是实测选出来的，没有第二套协议：

| 模型 | 耗时 | 价格 | 结论 |
|---|---|---|---|
| **qwen-image-2.1-turbo** | 3.2s | 0.10 元/张 | ✅ 默认，扁平白底最适合词卡 |
| qwen-image-2.0 | 2.1s | 0.20 元/张 | 更精细但贵一倍 |
| wan2.2-t2i-flash | 轮询超时 | 0.14 元/张 | ❌ 不可用 |
| wan2.7-image-pro | — | 0.50 元/张 | 太贵 |

上层完全感知不到这些差异。

**加一个新服务商**：

1. 继承 `Provider`，实现 `chatJson` / `rawChat`（其余按能力覆盖）
2. `Providers.current()` 里加分支
3. 设置页加一个选项按钮

调用点一行都不用改。

**注意**：两家都是全能力，`hasVoice()` / `hasImage()` 现在恒为 true，
保留这个判断是为了将来接入只支持文本的服务商时不用改调用点。

## 代码地图

```
LessonAgent.java    教案 Agent（循环 + 工具 + 提示词）
PaperAgent.java     试卷 Agent
LessonView.java     控件渲染器（title/text/word/sentence/target/choice/fill/audio/image/article）
QuizActivity.java   试卷答题页 + 判分
Lesson.java         教案生成入口、校验、兜底、字段归一化
Paper.java          试卷生成入口、判分
LessonJob.java      教案后台任务
PaperJob.java       试卷后台任务
LessonLog.java      工具调用日志（jsonl）
WordImg.java        配图（按「词 + 句子」绑定）
Print.java          全局打印：文档 JSON → PDF → 系统打印
FigureView.java     几何图形渲染器（grid / bricks / polygon / steps）
MathAgent.java      数学 Agent：识别题型 → 出同类型练习题
MathJob.java        拍照识题后台任务
MathStore.java      练习保存（json + 图形 png）
MathHistoryActivity 我的练习列表
Api.java            统一入口（内部按 Provider 分发）
Provider.java       服务商抽象基类
MiniMaxProvider     文本 / 图像 / TTS / ASR 全能力
DashScopeProvider   阿里百炼（生图同步、TTS 取 URL 下载）
Providers.java      服务商注册表（只有这两家）
```

---

## 数学：拍照识题

流程：**拍照 → 视觉模型描述图形结构 → Agent 出同类型题 → 本地渲染图形**

**核心决策：不让模型画图。** 模型只输出图形 JSON，由 `FigureView` 用 Canvas 画。
这样图形永远规整、可打印、可交互，不会出现「AI 画的图看不懂」。

图形 DSL：

| 类型 | 结构 | 用途 |
|---|---|---|
| `grid` | `{cols,rows,fills:[[列,行]],labels:{"列,行":"字"}}` | 数方块、数面积、涂色 |
| `bricks` | `{levels:[每层砖数],labels:true}` | 数砖块补墙 |
| `path` | `{start:[x,y],moves:[["R",3],["DR",1]],closed,dots}` | **轮廓首选**，按方向走 |
| `polygon` | `{points:[[x,y],...],closed,fill,outline,dots}` | 需要小数坐标时 |
| `group` | `{labels:["小狗","小猫"],children:[...]}` | 两个图形并排对比 |
| `shapes` | `{rows:[["sq","ci_d","?"]],labels:["第1组"]}` | **图形排列/找规律**，自动排版 |
| `canvas` | `{w,h,items:[{s:"circle",x,y,r,...}]}` | **万能兜底**，任意图形 |
| `steps` | `{steps:[[列,行],...]}` | 方块堆 |
| `cube` | `{n:3,paint:"red",labels:[...],marks:[...]}` | **立体图**（涂色问题、数小方块），真 3D 可旋转 |

坐标从 0 开始，左上角是 `[0,0]`。

**校验**：`MathAgent.figureValid()` 结构不对就返回错误让模型重写，
不会画一个空白图糊弄过去。

**周长 / 轮廓题首选 `path`**（按方向走）：

```json
{"type":"path","start":[1,1],
 "moves":[["R",3],["DR",1],["R",1],["D",1],["DL",1],["D",1],
          ["L",3],["U",1],["UL",1],["U",1]]}
```

方向：`R` 右 / `L` 左 / `D` 下 / `U` 上，`DR`/`DL`/`UR`/`UL` 是斜走。

**为什么用 path 而不是 polygon**：`polygon` 是「给一串点，相邻两点连直线」，
模型经常把斜线写成 `[2,0]→[3,0]→[3,1]` 这种直角拐弯，画出来就没有斜线了，
但它的答案又按有斜线来算，图答对不上。`path` 强制模型说「往右下走一格」，
斜线不会丢。

用 `polygon` 时的两个开关：

```json
{"type":"polygon","points":[[2,0],[4,0],[4,1],[5,1],[5,3],[4,3],[4,4],
                            [6,4],[6,6],[3,6],[3,4],[2,4],[2,6],[1,6]],
 "closed":true,"fill":false,"dots":true}
```

- `fill:false` 只描边，不填充（周长题的图本来就没有填充）
- `dots:true` 在每个顶点画小圆点，方便数「几条线段」
- 顶点要照着原图**逐点描**，不要简化成 4 个点的方块

**两个图形对比**用 `group`，渲染成并排两栏，打印时也打成一张图。

**图形排列题用 `shapes`**（位置由代码算，模型只填格子）：

```json
{"type":"shapes",
 "rows":[["sq","ci_d","tri","sq_d","ci","tri_d"],
         ["ci_d","tri","sq_d","ci","tri_d","sq"],
         ["tri","sq_d","ci","tri_d","?"]],
 "labels":["第1组","第2组","第3组"]}
```

代号：`sq` 正方形 / `ci` 圆 / `tri` 三角形；加 `_d` 是黑色（填充），
不加是白色（空心）；`?` 画问号；`""` 留空。

**为什么不让模型自己摆坐标**：第一版用 `canvas` 让它算 x/y，
结果图形全叠在一起、行也没对齐。改成行列自动排版后，
模型只需回答「这一格放什么」，位置永远整齐。

**万能兜底：`canvas`** —— 前面几种表达不了的图形，用基础图元自由组合：

```json
{"type":"canvas","w":11,"h":3,"items":[
  {"s":"square","x":0.2,"y":1,"size":0.8},
  {"s":"circle","x":1.5,"y":1.4,"r":0.4,"fill":true},
  {"s":"triangle","x":2.2,"y":1,"w":0.8,"h":0.8},
  {"s":"text","x":3.5,"y":1.4,"text":"?","size":0.6},
  {"s":"line","x1":0,"y1":2.2,"x2":10,"y2":2.2}
]}
```

| 图元 | 参数 |
|---|---|
| `square` / `rect` | `x,y,size` 或 `x,y,w,h` |
| `circle` | `x,y`（圆心）, `r` |
| `triangle` | `x,y`（左上角）, `w,h` |
| `line` / `arrow` | `x1,y1,x2,y2` |
| `poly` | `points:[[x,y],...]`, `closed` |
| `text` | `x,y,text,size` |

通用属性：`fill`（true 填充＝黑图形，false 只描边＝白图形）、
`color`（`red`/`#RRGGBB`）、`lw`（线宽，单位是格子数）。

`w`/`h` 是画布尺寸（相对单位），渲染时等比缩放到容器里。
**找规律、图形排列、数轴、分数图**这类题都用它。

**渲染**：单元格尺寸同时受宽高限制（`min(可用宽/列数, 可用高/行数)`），
所以 10×10 的网格在 200dp 高的容器里会自动缩小，不会溢出。

**立体图**：`cube` 是**真 3D**，不是固定视角的等轴测图。

- 每个小方块都作为独立几何体，6 个面各带法线
- 旋转矩阵 `Rx(pitch) * Ry(yaw)`，正交投影
- **面剔除**：只画 `nz > 0` 的面，所以永远看不到立方体内部的线
  （这就是「没有透视线」——不是隐藏，是根本没画）
- 按深度排序绘制（远的先画），配合法线明暗做出立体感
- **拖动旋转**：`onTouchEvent` 改 yaw/pitch，pitch 夹在 ±1.45 弧度。
  `ACTION_DOWN` 时 `requestDisallowInterceptTouchEvent(true)`，
  否则外层 ScrollView 会把手势抢走，拖起来一卡一卡的
- **性能**：3D 几何（方块 + 面）按 `n|exploded|painted|paint|marks` 缓存，
  拖动时只重新投影，不重建对象；Paint / Path / 可见面列表都复用。
  6 阶 = 1296 个面，拖动仍然跟手

  ⚠️ 缓存有个坑：`Face` 里**原始法线**（`onx/ony/onz`）和
  **投影后的 z**（`nz`）必须是两个字段。第一版把投影结果写回了法线字段，
  缓存之后第二次绘制法线就变成上帧的投影值，整个立方体被画成一片扁平的
  L 形板子。凡是加了缓存的几何数据，都要确认渲染过程不修改原始数据。
- **拆开**：`setExploded(true)` 让每个小方块缩小到 0.8 并拉开 1.45 倍

标注用三维坐标 `cell:[i,j,k]`（i 左右、j 上下、k 前后，都从 0 开始）：

```json
{"type":"cube","n":4,"paint":"red",
 "labels":[{"cell":[1,2,0],"text":"3"}],
 "marks":[{"cell":[0,3,0],"color":"#E67E22"}]}
```

2–6 阶都支持（6 阶 = 216 个小方块 / 1296 个面）。

**涂色**：`paint` 指定表面颜色（`red`/`blue`/…或 `#RRGGBB`）。
默认不涂，点「看答案」时 `FigureView.setPainted(true)` 才上色——
这样学生先看到原题（没涂色的立体图），看答案时才看到涂色效果。

`marks` 可以高亮个别小方块（比如「角上这 8 块有 3 面涂色」），
用三维坐标 `cell:[i,j,k]`。

**涂色只涂外表面**：只有落在大正方体表面的那个面才上色
（`i==0` / `i==n-1` / `j==0` / `j==n-1` / `k==0` / `k==n-1`），
内部小方块的 6 个面全是接缝，切开来是白的。
这样学生拆开看才能数出「3 面涂色的只有 8 个角」——
如果内部也涂红，整个立方体就是一片红，题目就失去意义了。

实测 3×3×3 拆开后：3 面 8 块、2 面 12 块、1 面 6 块、0 面 1 块，
和课本答案一致。

## 数学练习的保存

生成完自动存到 `filesDir/math/<id>.json`，同时把每个图形渲染成
`img-<id>/fN.png`（打印要用）。

```java
MathStore.save(ctx, result);       // 返回 id，并补上 figurePng
MathStore.list(ctx);               // 最新在前
MathStore.get(ctx, id);
MathStore.delete(ctx, id);
```

入口：数学首页 →「我的练习」。点进去用 `MathPhotoActivity` 带 `id` 打开，
和刚生成的界面完全一样（翻页、看答案、涂色、打印都能用）。

**单题重生成**：每题下面有「✏️ 改这题」，输入一句反馈
（「小兔子要有斜线」「数字改成 5」），只重生成这一题，其余不动。

`MathJob.regenerateOne(ctx, result, index, feedback)` 会带上
原题描述 + 当前这题 + 用户反馈，让模型只输出一道改好的题。
改完用 `MathStore.update()` 覆盖原文件并重渲染图形 png。

**为什么不做「自动校验图形像不像原题」**：几何是否忠实很难用规则判断，
误判会让正常的题被反复退回。交给用户一句话反馈更准。

**图形转图片**用 `MathStore.renderFigure()`：构造一个离屏 `FigureView`，
measure → layout → draw 到 Bitmap。必须在主线程调用。

## 积分

`Points.java` 全局积分（不分科目），存 `filesDir/points.json`：

- `add(subject, kind, points, label)` 获得（同日同 kind 幂等）
- `spend(item, points)` 消费，积分不足返回 -1
- `records(c)` 全部记录（最新在前）；记录带 `points`，负数是消费
- `todayPoints` 只算获得，`todaySpent` 只算消费，`streak` 只认获得

入口：首页顶栏「积分」、设置页「我的积分」卡片、我的工具「积分记录」→ `PointsActivity`。

## 打印（全局接口）

`Print.java` 是全局打印接口，任何页面都能调：

```java
Print.print(activity, Print.paper(paperJson));   // 调起系统打印机
Print.savePdf(ctx, doc, file);                    // 只生成 PDF
```

现成的文档转换器：

| 方法 | 输入 | 产出 |
|---|---|---|
| `Print.paper(paper)` | 试卷 JSON | 卷面 + 答案页（自动分页） |
| `Print.poem(text)` | 古诗/古文 JSON | 拼音、原文、背景、译文、注释 |
| `Print.lesson(lesson, unit)` | 教案 JSON | 逐屏的教学步骤 |
| `Print.mathPaper(result)` | 数学练习 | 题目 + 图形 + 答案页 |

**文档是一个 JSON DSL**，新增内容类型只要拼 blocks：

```json
{"title":"标题","blocks":[
  {"type":"h1","text":"..."},
  {"type":"h2","text":"..."},
  {"type":"h3","text":"..."},
  {"type":"p","text":"..."},
  {"type":"note","text":"..."},
  {"type":"center","text":"..."},
  {"type":"verse","text":"床前明月光，","pinyin":"..."},
  {"type":"passage","text":"..."},
  {"type":"item","index":1,"text":"题目","score":5},
  {"type":"option","letter":"A","text":"..."},
  {"type":"blank"},
  {"type":"kv","k":"词","v":"释义"},
  {"type":"hr"},
  {"type":"space","h":8},
  {"type":"pagebreak"},
  {"type":"image","path":"/sdcard/..."}
]}
```

排版规则：

- A4 595×842 点，页边距 48，页脚 40
- **分页按真实折行计算**，不会串页
- 中文按字折行，英文按宽度折行
- 页脚显示「当前页 / 总页数」

## 加新功能时的自检清单

- [ ] 内容结构是 JSON，且有块类型白名单
- [ ] 渲染器不认识就返回 null，不抛异常
- [ ] 工具一次只产出一个块，且返回 `remaining`
- [ ] 工具 schema 和提示词都写了"什么时候用"
- [ ] 共享状态线程安全
- [ ] 结构坏了能就地修，模型彻底失败有本地兜底
- [ ] 接入 `LessonLog`
- [ ] 走后台任务，页面只观察
- [ ] 出一版后自己用手机点一遍（不要只编译通过就交付）
