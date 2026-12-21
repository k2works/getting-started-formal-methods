---
type: ADR
title: "ADR 0010 - application モジュールは domain と同じ LARA 版 Scala でビルドする"
description: "cats-effect 3.6.0・fs2 3.11.0 は LARA 版 Scala 3.11.0-RC1 nightly でコンパイル・実行できた。application は domainTest と同じ設定にする。"
tags: [adr, build, scala, cats-effect, bolt-7]
status: approved
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-21T03:30:00Z }
sources:
  - resource: 0001-scala-and-stainless-versions.md
  - resource: ../../development/bouquet/bolt_7_plan.md
---

# ADR 0010 - application モジュールのビルド構成

日付: 2026-12-21

## ステータス

承認（2026-12-21、Bolt 7 の承認ゲート。外部ライブラリの導入は計画の承認時に承認済み）

## コンテキスト

domain は Stainless のため LARA 版 Scala 3 でコンパイルされる（ADR 0001）。application は domain の TASTy を読むので、同じ版が要る可能性があった（リスク R-10）。

## 決定

`application` は `domainTest` と同じ設定にする：`scalaOrganization := "ch.epfl.lara"`、`scalaVersion` は domain と同じ、`-experimental`、`scala3-library_3` と `scala-library` を除外。依存は cats-effect 3.6.0・fs2 3.11.0（grokkingfp-excersice と同じ版）。

## 結果

- スパイク（`SpikeSpec`）で、`Ref`・fs2 `Stream`・domain の型の参照がコンパイル・実行できた（2 件緑）。リスク R-10 は解消
- domain は application を知らない（依存は一方向）
