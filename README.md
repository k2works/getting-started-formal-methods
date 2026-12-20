# getting-started-formal-methods

形式手法入門。花束問題（フレール・メモワール WEB ショップ）の受注・在庫・発注・出荷を題材に、Scala・Stainless・TLA+・SPIN を学びながらプロトタイプを作ります。

## 計画

- [学習・開発計画](docs/plan/learning_development_plan.md)（12 週間、AI-DLC の Unit・Bolt で進める）
- 業務ルールの正本: [case-study-bouquet-ai-dlc の要件定義](https://github.com/k2works/case-study-bouquet-ai-dlc/blob/main/docs/requirements/bouquet/requirements_definition.md)

## AI-DLC

[aidlc-workflows](https://github.com/awslabs/aidlc-workflows) で進めます。`aidlc/` は [claude-code-booster](https://github.com/k2works/claude-code-booster) の AI-DLC テンプレート生成器で作ったものです。

```
aidlc/spaces/default/
├── memory/
│   ├── team.md        チームのルール（booster のガイドから）
│   └── project.md     このプロジェクトのルール（形式手法の規律）
└── knowledge/
    ├── documents/booster/   ガイドの原本
    ├── aidlc-shared/        全エージェントが読む参照ガイドの索引
    └── aidlc-*-agent/       エージェント別の参照ガイドの索引
```

1. AI-DLC を入れて `/aidlc` を一度動かします
2. `/aidlc knowledge sync` でガイドの原本を文書カタログに登録します
3. `.claude/agents/aidlc-*` と `.claude/knowledge/` は AI-DLC の所有物なので編集しません
