---
name: generating-aidlc-template
description: AI-DLC（aidlc-workflows）を使うプロジェクトの出発点になるテンプレートリポジトリを、booster のガイドから作る。`npx boost --aidlc-template` で骨組み（エージェント別の参照ガイド索引・ガイド原本・team.md）を生成し、その後エージェントごとの短い知識ファイルへの要約とルールの見直しを、人の承認を取りながら進める。「AI-DLC のテンプレートリポジトリを作りたい」「aidlc-workflows のエージェントに booster のガイドを読ませたい」「AI-DLC のチーム知識を用意したい」「エージェントのパーソナリティを調整したい」といった場面で発動する。booster 独自の文書ベースの AI-DLC 運用へ移行するのは migrating-ai-dlc が担う。
---

# AI-DLC テンプレートリポジトリ生成

aidlc-workflows（AI-DLC のエンジン）を使うプロジェクト向けに、エージェントが読む **知識** とチームの **ルール** を持つテンプレートリポジトリを作る。

役割は AI-DLC の信条どおりに分ける。

| 担当 | やること |
| :--- | :--- |
| 道具（`npx boost --aidlc-template`） | 決まった形の骨組みを毎回同じに作る。フォルダ名の検査もここで行う |
| このスキル（Claude） | ガイドを読み、エージェントごとの短い知識に要約し、ルールの過不足を提案する |
| 人 | 振り分けとルールを承認する。何を知識にし、何をルールにするかを決める |

`migrating-ai-dlc` は booster 独自の文書ベースの AI-DLC 運用（docs/ や PROJECT.md）への移行を担う。本スキルは aidlc-workflows の `aidlc/` フォルダを作る。両者は別物なので混ぜない。

同じディレクトリに `PROJECT.md` があれば必ず読む。出力先や対象プロジェクトの固有値はそこにある。

## 進め方

### 1. 骨組みを生成する

```bash
npx boost --aidlc-template <出力先>            # 既定の出力先は aidlc-template
npx boost --aidlc-template <出力先> --space <名前> # スペース名を変えるとき（既定は default）
```

出力先が空でなければ止まる。上書きしてよいと人が言ったときだけ `--force` を付ける。

生成されるもの:

- `aidlc/spaces/<space>/knowledge/documents/booster/`: ガイドの原本
- `aidlc/spaces/<space>/knowledge/<エージェント名>/booster-guides.md`: そのエージェント向けの参照ガイドの索引（場所と要旨）
- `aidlc/spaces/<space>/memory/team.md`・`project.md`: ルール
- `README.md`、`.aidlc-template.json`（生成したファイルと振り分けの一覧）

振り分けは `lib/aidlc-content/booster/mapping.json`（パッケージ内）が決める。生成後は `.aidlc-template.json` の `agents` を見て、人に振り分けの表を示す。

### 2. 知識を要約する（1 エージェントずつ、承認を取る）

索引だけでは、エージェントは必要なときにガイドを読みに行くだけになる。よく使う判断は短い知識ファイルにすると確実に効く。

1. 対象のエージェントを人と決める（まず architect・developer・quality から始めるのがよい）
2. 索引にあるガイドを読み、そのエージェントのステーションで使う判断だけを抜き出す
3. `knowledge/<エージェント名>/<テーマ>.md` に、**1 テーマ 1 ファイル**、箇条書き中心で書く。ファイル名は英小文字とハイフン（例: `adr-style.md`、`tdd-cycle.md`）
4. 下書きを人に見せ、承認されてから保存する

書かないもの:

- ガイドの丸写し（原本は `documents/` にある）
- 「必ず〜する」「〜は禁止」のような差し戻し基準。これはルールに書く（次の手順）
- 特定プロジェクトの値。それは各プロジェクトの `project.md` か知識に書く

### 3. ルールを見直す

`memory/team.md` には、booster のガイドから「守られなければ差し戻す」規律だけを入れてある（TDD の三原則、Conventional Commits など）。

- 迷ったら「レビューで却下する理由になるならルール、参考にするだけなら知識」で分ける
- 見出し（`## Way of Working` など）は AI-DLC の形なので変えない
- 追加・削除の案を一覧にして人に承認を取る

### 4. 検査する

- 知識フォルダ名がエージェント名と完全一致しているか（AI-DLC は一致しないフォルダを黙って読み飛ばす）。名前の一覧は `lib/aidlc-template/index.js` の `KNOWLEDGE_DIRS`
- 知識ファイルの拡張子が `.md` か
- `.claude/agents/aidlc-*` や `.claude/knowledge/` を編集していないか。これらは AI-DLC の所有物で、編集すると更新が止まる

### 5. テンプレートとして公開する

人の確認を取ってから行う（リポジトリの作成と公開設定は外部への操作）。

```bash
gh api -X PATCH repos/<owner>/<repo> -F is_template=true
```

各プロジェクトでは「Use this template」から作るか、`aidlc/` をコピーする。AI-DLC を入れて `/aidlc` を一度動かし、`/aidlc knowledge sync` でガイド原本を文書カタログに登録する。承認ゲートで「このステージで使っているチームの知識は何？」と聞けば、知識が読まれているか確かめられる。

## 別のガイド集から作るとき

道具は booster に依存しない。別の `mapping.json` を用意すれば、他のガイド集からも同じ形のテンプレートを作れる。

```bash
node node_modules/@k2works/claude-code-booster/lib/aidlc-template/cli.js --content <mapping.json のあるディレクトリ> --out <出力先>
```

`mapping.json` の形は `lib/aidlc-content/booster/mapping.json` を手本にする。
