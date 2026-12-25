```mermaid
%%{init: {"themeVariables": {"cScale0": "#c0392b", "cScale1": "#2471a3", "cScale2": "#27ae60"}, "radar": {"curveTension": 0}}}%%
radar-beta
  title 参考値の評価（ensuring なし・clone なし）
  axis guarantee["保証の強さ"], perf["実行性能"], memory["メモリ・起動"], verify["検証コスト"], size["記述量"], concurrency["並行安全性"], maturity["成熟・導入"]
  curve scala["Scala"]{4.0, 2.0, 2.0, 5.0, 5.0, 1.0, 2.0}
  curve kotlin["Kotlin"]{2.5, 2.5, 2.0, 4.0, 5.0, 2.0, 1.5}
  curve rust["Rust"]{4.0, 5.0, 5.0, 4.5, 1.0, 5.0, 1.0}
  max 5
  min 0
  ticks 5
  graticule polygon
```
