# 学一学（com.dsh.study）

纯原生 Java，零第三方依赖，在本机（arm64 Android + proot Ubuntu）直接编译出 APK。

## 功能

| 模块 | 说明 |
|---|---|
| 教材 | 牛津上海版（上海教育出版社）英语 1A–9B 共 18 册、2470 词，按「册次 → 单元」浏览，显示每单元生词数与学习进度 |
| 今日阅读 | 按当前单元的生词表，用 MiniMax 生成 120–170 词短文 + 配图 + 生词表 + 3 道理解题；**进 App 就自动开始**，还会提前把明天的备好 |
| 朗读 | MiniMax TTS 合成整篇课文，**逐词高亮**（卡拉OK 式），语速/音色可调；生词表里点任意单词也能单独发音 |
| 跟读评分 | 录音 → MiniMax ASR 识别 → 客观逐词比对（读对/读错/漏读）+ 模型主观评价（流利度/完整度/建议） |
| 生词卡 | 教材词表打乱出卡，点卡片翻面看中文；**听发音**（TTS，按词缓存）、**跟读评分**（录音→ASR→准确率，≥70 自动记为认识）；可只复习不认识的 |
| 设置 | API Key 配置（可改可换 + 测试连接）、音色、语速、学习统计 |

## 每日阅读为什么不用点按钮了

1. 打开 App（`MainActivity.onResume` / 今日页 `reload`）→ `DailyAuto.kick`：今天还没有就立刻
   派一个 `Job` 去生成，页面直接显示「正在生成」。
2. 今天这篇有了 → `DailyAuto.ahead`：另起一条线程把**明天**那篇也写出来（写进 `daily/`，
   文件名是明天的日期），第二天打开零等待，今日页底部会显示「明天的阅读已提前备好」。
3. 失败不刷屏：同一天、同一单元 10 分钟内不自动重试，卡片上给「上次失败：…」和手动按钮。
4. 开关在「我的 → 科目设置 → 自动生成」：`打开就自己写`、`提前备好明天`（默认都开）。

## 平板 / 横屏

- **窄屏**（<600dp）：底部三个页签「今日 / 教材 / 设置」。
- **宽屏**（≥600dp，平板或手机横屏）：左侧常驻教材与单元列表，右侧显示今日阅读或设置。
- 阅读页宽屏为**左图右文双栏**（左：插图 + 生词表，右：正文 + 理解题）。
- 旋转屏幕 Activity 会重建并重新排版（数据都存在本机，重建无损）。

## 架构：壳 + 科目

```
SubjectPickerActivity        首页 = 科目路由（英语 / 数学 / 语文…）
   ├── 英语  → MainActivity（今日 / 教材 / 设置）
   │             ├── ReadingActivity   阅读
   │             └── WordCardActivity  生词卡
   ├── 数学  → 待接入
   ├── 语文  → 待接入
   └── 设置  → SettingsActivity（全局，不属任何科目）
```

加一个科目只要三步：

1. `Subject.all()` 里加一条（id / 名称 / 图标 / 颜色 / enabled）
2. 写该科目的 Activity，在 `SubjectPickerActivity.openSubject()` 里分发
3. 该科目的数据放 `assets/subjects/<id>/`，本地键名用 `Keys.useSubject("<id>")` 加前缀

### 设置分两层

| 层级 | 内容 | 存放 |
|---|---|---|
| 全局设置（`SettingsActivity`） | MiniMax API Key、关于 | `api_key`，不分科目 |
| 科目设置（`SubjectSettingsPage`） | 朗读音色、语速、当前教材、学习统计、清空进度 | `en.voice`、`en.speed`、`en.book_slug`… |

英语工作区的「设置」页签是科目设置，底部有「全局设置 ›」入口；
首页右上角的「设置」直接进全局设置。

存储已按科目隔离：英语 `en.book_slug`、`en.done_sh3a_1`…，
将来数学是 `ma.*`，互不打架。

## 代码结构

```
java/com/dsh/study/
├── SubjectPickerActivity  首页：科目卡片 = 上层路由
├── Subject.java           科目注册表
├── SettingsActivity.java  全局设置（API Key / 关于）
├── GlobalSettingsPage.java  全局设置内容
├── SubjectSettingsPage.java 科目设置内容（英语：音色/语速/统计/清空进度）
├── Voice.java             音色与语速（科目级）
├── Keys.java              按科目加前缀的本地键名
├── MainActivity.java      英语工作区，窄屏页签 / 宽屏双栏
├── TodayPage.java        今日阅读：生成、缓存、历史
├── BooksPage.java        教材册次与单元列表、进度
├── SettingsPage.java     API Key、音色、语速、统计
├── ReadingActivity.java  阅读页：朗读高亮、跟读评分
├── WordCardActivity.java 生词卡（离线背单词）
├── Api.java              MiniMax 客户端（文本/图像/TTS/ASR）
├── Daily.java            每日阅读生成 + 本地缓存（支持指定日期，便于提前备稿）
├── DailyAuto.java        每日阅读自动化：进 App 自动生成、提前备明天、失败冷却
├── Job.java              后台生成任务（按 册次+单元+日期 区分，切页不中断）
├── Textbook.java         教材数据模型 + assets 读取
├── Score.java            客观逐词评分 + 模型主观评价
├── Words.java            分词、LCS 对齐、语速
├── Pref.java             SharedPreferences 封装
├── Ui.java               纯原生 UI 小工具（含 isWide 宽屏判断）
└── Img.java              图片解码
```

## MiniMax 接口

| 能力 | 端点 | 模型 |
|---|---|---|
| 文本（输出 JSON） | `POST /v1/chat/completions` | MiniMax-M3.1-Flash |
| 插图 | `POST /v1/image_generation` | image-01 |
| 朗读 | `POST /v1/t2a_v2` | speech-2.8-hd |
| 识别 | `POST /v1/speech_to_text` | asr-1.0 |

详见 `/root/workspace/english-app/API-NOTES.md`。

## 构建

```bash
bash /root/workspace/study-app/build.sh
```

走技能脚本 `phone-android-build/scripts/build-apk.sh`（aapt2 → javac → d8 → zipalign → apksigner），
产物 `out/study.apk`，并自动复制到 `/sdcard/Download/DSH-Go/学一学.apk`。

**签名密钥固定在 `keystore/debug.keystore`，别删**——删了换新密钥就装不上，只能卸载重装（丢数据）。

## 教材数据

`assets/textbooks/*.json` 由 `/root/workspace/english-app/tools/` 里的脚本从
「国家中小学智慧教育平台」抓取并用 MiniMax 读图生成（见 `textbook-smartedu` 技能）。

assets 文件名必须纯 ASCII（`g3a.json`），中文名在 JSON 字段里——中文名经 aapt2 打包会乱码。

## 权限

- `INTERNET`：调 MiniMax 接口
- `RECORD_AUDIO`：跟读录音（运行时申请）

## 数据存放（全部在本机，重启不丢）

| 目录 | 内容 |
|---|---|
| `filesDir/daily/` | 每次生成的文章（`日期-册次-u单元-时分秒.json`，**不覆盖**，历史都留着） |
| `filesDir/img/` | 生成的文章插图 |
| `filesDir/tts/` | 课文朗读音频 + 配套字幕时间轴（按 文本+音色+语速 命名，**听过不再请求**） |
| `filesDir/wordtts/` | 单词发音 |
| `filesDir/rec/` | **用户录音**（`read-*.m4a` / `word-*.m4a`），可回放 |
| `filesDir/records/` | 跟读评分记录（准确率、逐词状态、识别原文、点评、录音路径） |

注意不用 `getCacheDir()`：系统清缓存会把它们删掉。
