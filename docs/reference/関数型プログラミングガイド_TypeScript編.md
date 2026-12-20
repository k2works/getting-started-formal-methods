---
type: Reference
title: "関数型プログラミングガイド（TypeScript 編）"
description: "TypeScript と Effect v4 で関数型プログラミングを実践するためのガイド。純粋関数からエラーの型表現、副作用の管理、並行処理、イベントソーシングによるアーキテクチャ設計、ESLint のカスタムルールまでを一本の流れで整理する。"
tags: [reference, typescript, functional-programming, effect]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-11-28T09:40:27Z }
---

# 関数型プログラミングガイド（TypeScript 編）

## このガイドについて

関数型プログラミング（FP）は、状態の書き換えではなく値の変換でプログラムを組み立てる考え方である。変更を楽に安全にできるソフトウェアを作るための技術的な手段のひとつであり、副作用を境界に押し出し、型で失敗を表し、小さな関数を合成する。

本ガイドは、TypeScript でこの考え方を実践するための要点を整理する。次の 2 つの学習記事を元にしている。

| 出典 | 内容 | 本ガイドでの扱い |
| --- | --- | --- |
| Grokking Functional Programming TypeScript 版（全 6 部、以下 **Grokking 版**） | 純粋関数、イミュータブルなデータ、Option/Result、Effect、ストリーム、並行処理、テスト | 第 1〜5 章の骨格 |
| Zettai TypeScript FP 版（全 13 章、From Objects to Functions 演習、以下 **Zettai 版**） | ToDo アプリを題材にした HTTP、ドメインモデリング、イベントソーシング、CQRS、バリデーション、ログと JSON | 第 6〜10 章の骨格 |

- **対象**: TypeScript の経験があり、実践的な FP を身につけたい開発者。
- **使うもの**: [Effect](https://effect.website/) v4。fp-ts は使わない（Zettai 版の ADR-053。fp-ts の公式 README は Effect-TS への合流を告知している）。Grokking 版は第 1 章から Effect の `pipe`、`Array`、`Option` を使う。
- **コード例**: 出典の実装から抜粋している。コメントは省き、長いコードは一部だけを載せた。**このガイドのために書き下ろしたコードは、2.1 節の浅い `readonly` と `as const` の例、2.3 節の `reduce` の例、3.1 節の nullable の例、第 9 章の ESLint の設定と確認用コードである。** 書き下ろした箇所には、その旨を書いた。
- **表記**: `Array as Arr` のように、Effect の `Array` は組み込みの `Array` と区別して `Arr` の名前で読み込む。

### 版と確認の状況

2 つの出典は、版が違う。本ガイドは、**Zettai 版の固定版を推奨の構成にする。**

| | Grokking 版（第 1〜5 章が中心） | Zettai 版（第 6〜10 章が中心。推奨） |
| --- | --- | --- |
| effect | 4.1.7 | 4.1.6（`^` や `~` を使わず固定） |
| TypeScript | 5.9.3 | 7.0.2 と `@effect/tsgo` 0.73.7 |
| vitest / fast-check | 1.6.1 / 3.23.2 | 5.1.2 / 4.11.0 |
| 2026-11-28 に確認したこと | 実装の写しで、390 件のテストと `tsc`（テストのコードを含む）が成功 | `npm run check:all`（型検査、lint、整形の確認、全 step のテストと smoke）が成功 |

確認は Windows の開発機（Node 22）で行った。**Grokking 版のコードを、effect 4.1.6 と TypeScript 7.0.2 の組み合わせでは確かめていない。** 書き下ろしの例は、TypeScript 7.0.2 の型検査と Node での実行で確かめた。第 9 章の確認の条件は、9.6 節に書いた。

### Kotlin との違い

同じ構成で書いた [Kotlin 編](./関数型プログラミングガイド_Kotlin編.md) と比べると、TypeScript は型が実行時に消え、型の互換性を構造で判断する。そのぶん、境界の実行時の検査と、機械で守れない規約が増える。

| | TypeScript | Kotlin |
| --- | --- | --- |
| 型の同一性 | 構造的。同じ形の型は混ざる。区別には Brand を使う | 名前的 |
| 不変性 | `const` は再代入を防ぐだけ。`readonly` は型の上の約束で、浅い | `val` は再代入を防ぐだけ。`List` は読み取り専用のビュー |
| 失敗の型 | `T \| undefined`、Effect の `Option` と `Result` | nullable、Arrow の `Either` と `Raise` |
| 代数的データ型 | `_tag` を持つ判別共用体、`Data.TaggedEnum` | `sealed interface` |
| 逐次の合成 | `Option.gen`、`Result.gen`、`Effect.gen` | `either { }` と `bind()`、`suspend` |
| 副作用の型付け | `Effect<A, E, R>`（値として組み立てる） | `suspend` |
| 静的解析 | tsconfig、`@effect/tsgo`、Oxlint、ESLint | detekt、ktlint、PMD |

## 全体像

```mermaid
flowchart LR
    A[1. 基礎<br>純粋関数] --> B[2. 関数型スタイル<br>不変データと高階関数]
    B --> C[3. 型で表すエラー<br>undefined Option Result]
    C --> D[4. 副作用の管理<br>Effect Stream]
    D --> E[5. 並行処理<br>Ref Fiber]
    C --> F[6. 代数構造の実用<br>ファンクタ モナド アプリカティブ]
    F --> G[7. アーキテクチャ<br>イベントソーシング CQRS]
    D --> G
    E --> G
    G --> H[8. テスト戦略<br>型テスト プロパティベース]
    H --> I[9. 静的解析<br>tsgo Oxlint ESLint]
```

| 章 | 主題 | 一言で言うと |
| --- | --- | --- |
| 1 | 基礎 | 同じ入力には同じ出力。外に触れない |
| 2 | 関数型スタイル | 変更せず、新しい値を作る。関数を値として渡す |
| 3 | 型で表すエラー | 失敗を例外ではなく戻り値の型で表す |
| 4 | 副作用の管理 | 副作用を「実行しない記述」として値にする |
| 5 | 並行処理 | 共有状態と寿命を、型と構造で管理する |
| 6 | 代数構造の実用 | 合成のパターンに名前を付け、法則をテストで確かめる |
| 7 | アーキテクチャ | 状態を事実（イベント）の列として扱う |
| 8 | テスト戦略 | 性質を言い切り、壊してテストが落ちることを確かめる |
| 9 | 静的解析とルール設定 | 機械で守れる規約を決める。ESLint のカスタムルールも作る |

全体を通した注意は 1 つである。**型が守るのは、型に書いたものの扱い忘れである。** 型に書かなかったことと、書いても意味までは表せないことは、規約とテストに残る（10.2 節）。

---

## 1. 基礎: 純粋関数

### 1.1 命令型と関数型

命令型は「どうやるか」の手順を書き、関数型は「何であるか」の定義を書く。

```typescript
// 命令型でワードスコアを計算
export const calculateScoreImperative = (word: string): number => {
  let score = 0
  for (const _ of word) {
    score += 1
  }
  return score
}
```

```typescript
// 関数型でワードスコアを計算
export const wordScore = (word: string): number => word.length
```

| 概念 | 命令型 | 関数型 |
| --- | --- | --- |
| 焦点 | 手順（How） | 結果（What） |
| 状態 | 変更する（`let`） | 変換する（`const`） |
| ループ | `for` / `while` | `map` / `filter` / `reduce` |
| データ | ミュータブル（`T[]`） | イミュータブル（`ReadonlyArray<T>`） |
| 関数の形 | ブロック本体 + `return` | 式本体のアロー関数 |

小さな関数は、`pipe` で順につなぐ。上から下へ、値が流れる順に読める。

```typescript
export const calculateBoundedScore = (word: string): number =>
  pipe(
    word,
    wordScore,
    double,
    getBoundedScore
  )
```

### 1.2 純粋関数

純粋関数は次の 2 つを満たす。

1. 同じ入力には常に同じ出力を返す。
2. 副作用がない（外部状態を変更しない）。

```typescript
export const increment = (x: number): number => x + 1

export const getFirstCharacter = (s: string): string => s.charAt(0)

export const add = (a: number, b: number): number => a + b
```

式本体で書くことは純粋さの手がかりにはなるが、保証にはならない。乱数やシステム時計は **隠れた入力** であり、引数が同じでも結果が変わる。Effect では、時計と乱数を値として扱い、実行のときに差し替えられる。

```typescript
export const getCurrentTime: Effect.Effect<number> = Clock.currentTimeMillis
export const getRandomNumber: Effect.Effect<number> = Random.next
```

**TypeScript の型は、純粋かどうかを区別しない。** Zettai 版は、核のイベントの畳み込み（第 7 章）に `console.log`、現在時刻、乱数、待たない `fetch` を書き足す実験をした。型検査、lint、テストは、すべて通った。核の関数が純粋なのは「そう書いたから」であり、型が保証した結果ではない。機械で止める方法は 9.6 節で扱う。

テストも同じで、性質が通ることは実装の正しさを言い切らない。Zettai 版の第 1 章では、常に 0 を返す実装でも、書いた 2 本の性質テストが通った。性質は、具体的な値の例と組にする（8.3 節）。

### 1.3 状態を持つクラスの問題

状態をクラスに持たせると、状態同士の食い違いが生まれる余地ができる。次のカートは、内部の配列の参照をそのまま返すため、呼び出し側が `addItem` を通さずに中身を変えられる。そうすると、割引の有無を表すフラグ `bookAdded` と中身が食い違う（Grokking 版の記事の例）。

```typescript
class ShoppingCartBad {
  private items: string[] = []
  private bookAdded = false

  addItem(item: string): void {
    this.items.push(item)
    if (item === 'Book') {
      this.bookAdded = true
    }
  }

  getDiscountPercentage(): number {
    return this.bookAdded ? 5 : 0
  }

  getItems(): string[] {
    return this.items  // 問題: 内部状態への参照を返している
  }
}
```

状態をやめて、中身を引数で受け取る純粋関数にすると、食い違いの余地が最初からなくなる。

```typescript
export const getDiscountPercentage = (items: readonly string[]): number =>
  items.includes('Book') ? 5 : 0
```

**純粋関数の利点**: テストが入力と出力の確認だけで済む。呼び出しを値に置き換えても意味が変わらない（参照透過性）ので、読んで理解しやすい。

---

## 2. 関数型スタイル: 不変データと高階関数

### 2.1 readonly は不変の保証ではない

不変なデータは、型で `readonly T[]`（`ReadonlyArray<T>`）と `readonly` の項目で表し、変更は新しい値を作ることで書く。

```typescript
export const appended = <T>(
  lst: readonly T[],
  element: T
): readonly T[] => [...lst, element]
```

```typescript
export interface Point {
  readonly x: number
  readonly y: number
}
```

```typescript
export const withX = (point: Point, newX: number): Point => ({
  ...point,
  x: newX,
})
```

`Map` も同じで、写しを作ってから変える。

```typescript
export const updateMap = <K, V>(
  m: ReadonlyMap<K, V>,
  key: K,
  value: V
): ReadonlyMap<K, V> => new Map([...m, [key, value]])
```

ただし、**`readonly` は型検査の上の約束で、実行時には何もしない。** 次の例は、このガイドのために書き下ろした。

```typescript
// readonly は型の上の約束で、同じ配列を指す別の参照は書き換えられます
const mutable = ["a", "b"]
const view: ReadonlyArray<string> = mutable
mutable.push("c")
assert.deepEqual(view, ["a", "b", "c"])
```

また、`Readonly<T>` は直下の項目だけを読み取り専用にする。入れ子まで型に表すには、項目ごとに `readonly` を書くか、リテラルなら `as const` を使う。`Object.freeze` は実行時に効くが、これも浅い。

```typescript
// Readonly<T> は浅い
type Cart = { items: string[] }
const cart: Readonly<Cart> = { items: [] }
cart.items.push("Book")
assert.deepEqual(cart.items, ["Book"])
// @ts-expect-error 直下の項目は代入できない
cart.items = []
```

```typescript
// as const はリテラルの全体を readonly にする
const config = { colors: ["red", "green"], retry: { times: 3 } } as const
export const typeOnly = () => {
  // @ts-expect-error 入れ子の項目も代入できない
  config.retry.times = 4
  // @ts-expect-error push が型にない
  config.colors.push("blue")
}
```

```typescript
// Object.freeze は実行時に効くが、浅い
const frozen = Object.freeze({ tags: ["a"] })
frozen.tags.push("b")
assert.deepEqual(frozen.tags, ["a", "b"])
assert.equal(Object.isFrozen(frozen.tags), false)
```

型の約束は、次の書き方で越えられる。Zettai 版で確かめた例である。

| 越え方 | 起きること |
| --- | --- |
| `ReadonlyMap` を `as Map` にする | 書き換えられる。共有している空の状態を書き換えると、それを出発点にするほかの処理まで変わる |
| `Object.assign` の第 1 引数に渡す | `readonly` の項目があっても型検査を通る |
| `readonly` の項目を持つ値を、緩い型の変数に代入する | **`as` を書かずに**、その変数を通して項目を書き換えられる |

3 つ目は、Brand を持つ項目にも当てはまる。型は「少なくともこれを持つ」と約束し、「これしか持たない」「誰も書き換えない」とは約束しない。可変な参照を共有しないことは、規約として守る。

配列の操作は、元を書き換えるものと、新しい配列を返すものがある。`sort`、`reverse`、`splice` は元を書き換え、`toSorted`、`toReversed`、`with` は新しい配列を返す（`lib` に `es2023` が要る）。Zettai 版は、状態の中の 1 件の置き換えを `with` で書く。

```typescript
export const withStatus = (
  items: ReadonlyArray<ToDoItem>,
  { description, newStatus }: Pick<ItemStatusChanged, "description" | "newStatus">
): ReadonlyArray<ToDoItem> | undefined => {
  const index = items.findIndex((item) => item.description === description)
  const target = items[index]
  return target === undefined ? undefined : items.with(index, { ...target, status: newStatus })
}
```

比較関数のない `toSorted` と `sort` は、文字列として並べる。次の確認も書き下ろしである。

```typescript
assert.deepEqual([10, 9, 1].toSorted(), [1, 10, 9])
```

### 2.2 関数を値として渡す

関数は引数にも戻り値にもなる。変わる部分を関数として外から渡すと、同じ枠組みで振る舞いを差し替えられる。

```typescript
export const rankedWords = (
  words: readonly string[],
  wordScore: (word: string) => number
): readonly string[] =>
  pipe(
    words,
    Arr.sort(Order.flip(Order.mapInput(Order.Number, wordScore)))
  )
```

`Order` は、比較の仕方を値にしたものである。`Order.mapInput` で「何を比べるか」を、`Order.flip` で向きを変える。Effect の `Arr.sort` は、元の配列を書き換えない。

```typescript
export const score = (word: string): number =>
  word.replace(/a/gi, '').length
```

```typescript
export const bonus = (word: string): number =>
  word.includes('c') ? 5 : 0
export const penalty = (word: string): number =>
  word.includes('s') ? 7 : 0
```

### 2.3 map / filter / reduce

| 操作 | 役割 |
| --- | --- |
| `map` | 各要素を変換する（要素数は同じ） |
| `filter` | 条件に合う要素だけ残す |
| `reduce` | 初期値から畳み込んで 1 つの値にする |

```typescript
export const sumAll = (numbers: readonly number[]): number =>
  pipe(
    numbers,
    Arr.reduce(0, (acc, n) => acc + n)
  )
```

組み込みの `reduce` は、初期値を省くと、空の配列で例外を投げる。型には現れないので、初期値を必ず渡す。次の確認は書き下ろしである。

```typescript
// 初期値のない reduce は空配列で例外を投げる
const empty: ReadonlyArray<number> = []
assert.equal(empty.reduce((a, b) => a + b, 0), 0)
assert.throws(() => empty.reduce((a, b) => a + b), TypeError)
```

初期値が自然に決まらない場合は、結果がないことを型で表す。Effect では、配列が空でないことを確かめてから、空でない配列向けの関数を呼ぶ。

```typescript
export const safeMax = (numbers: readonly number[]): Option.Option<number> =>
  Arr.isReadonlyArrayNonEmpty(numbers)
    ? Option.some(Arr.max(numbers, Order.Number))
    : Option.none()
```

繰り返しを自分の再帰で書くと、件数だけ呼び出しが積み重なる。Zettai 版の測定では、再帰の再生は数千件で `RangeError` になり、`reduce` は 20 万件でも成功した。限界の件数は環境で変わるので、「件数に上限がない列は、再帰で畳み込まない」と覚える。

### 2.4 関数を返す関数とカリー化

条件を関数として組み立てて返すと、同じ `filter` に別の条件を渡せる。

```typescript
export const largerThan = (n: number): ((i: number) => boolean) =>
  (i) => i > n
export const divisibleBy = (n: number): ((i: number) => boolean) =>
  (i) => i % n === 0
```

複数の引数を 1 つずつ受け取る形（カリー化）にすると、先頭の引数だけ与えた部分適用で、新しい関数を作れる。変わりにくい引数を先に、データを最後に置くと、`pipe` に並べやすい。

```typescript
export const highScoringWordsWithThreshold =
  (wordScoreFn: (word: string) => number) =>
  (higherThan: number) =>
  (words: readonly string[]): readonly string[] =>
    pipe(
      words,
      Arr.filter((word) => wordScoreFn(word) > higherThan)
    )
```

### 2.5 flatMap

`map` で「配列を返す関数」を適用すると結果がネストする。`flatMap` は適用と平坦化を一度に行う。

```typescript
export const getAllAuthors = (books: readonly Book[]): readonly string[] =>
  pipe(
    books,
    Arr.flatMap((book) => book.authors)
  )
```

`flatMap` が返す配列の大きさは自由で、要素数を増やすことも、減らす（`filter` の代わりにする）こともできる。

```typescript
export const withIncremented = (
  numbers: readonly number[]
): readonly number[] =>
  pipe(
    numbers,
    Arr.flatMap((n) => [n, n + 10])
  )
export const filterEvenViaChain = (
  numbers: readonly number[]
): readonly number[] =>
  pipe(
    numbers,
    Arr.flatMap((n) => (n % 2 === 0 ? [n] : []))
  )
```

`flatMap` を入れ子にすると深くなる。

```typescript
export const recommendationFeed = (books: readonly Book[]): readonly string[] =>
  pipe(
    books,
    Arr.flatMap((book) =>
      pipe(
        book.authors,
        Arr.flatMap((author) =>
          pipe(
            bookAdaptations(author),
            Arr.map(
              (movie) =>
                `You may like ${movie.title}, because you liked ${author}'s ${book.title}`
            )
          )
        )
      )
    )
  )
```

`Option`、`Result`、`Effect` の入れ子は、`gen` で平らに書ける（3.3 節、4.2 節）。配列の入れ子を平らに書く方法は、出典では扱っていない。

---

## 3. 型で表すエラー

例外は関数の型に現れず、呼び出し側が処理を忘れても型検査は通る。失敗の可能性を戻り値の型に出すと、扱いを型検査に求められる。

### 3.1 undefined と null

値がないことだけを表すなら、`T | undefined` で足りる場面がある。`strict` を有効にすると、扱いを忘れた箇所が型検査で止まる。この節の例は、書き下ろしである。

```typescript
export const safeDivide = (a: number, b: number): number | undefined =>
  b === 0 ? undefined : a / b
```

```typescript
export const toInt = (text: string): number | undefined => {
  const trimmed = text.trim()
  return /^-?\d+$/.test(trimmed) ? Number(trimmed) : undefined
}

export const addStrings = (a: string, b: string): number | undefined => {
  const x = toInt(a)
  if (x === undefined) return undefined
  const y = toInt(b)
  if (y === undefined) return undefined
  return x + y
}
```

文字列から数への変換は、組み込みの関数だけでは失敗が見えない。`Number("")` は `0`、`Number.parseInt("12abc", 10)` は `12` になる。形を確かめてから変換する。

**フォールバックには `??` を使い、`||` を使わない。** `??` は左が `null` か `undefined` の場合だけ右を使う。`||` は、`0` や空文字列でも右を使う。

```typescript
assert.equal(safeDivide(0, 1) ?? -1, 0)
assert.equal(safeDivide(0, 1) || -1, -1)
```

入れ子の項目は、`?.` と `??` で読む。

```typescript
type User = { readonly profile?: { readonly nickname?: string } }
export const nickname = (user: User): string => user.profile?.nickname ?? "(none)"
```

非 null 表明（`!`）と型アサーション（`as`）は、型検査に「確かめた」と言い張る書き方で、実行時には何も確かめない。配列の添字の読み取りは、`noUncheckedIndexedAccess` を有効にすると `T | undefined` になる（9.2 節）。

### 3.2 Option と Result

Effect の `Option<A>` は、値があるか（`Some`）ないか（`None`）を表す。合成の道具がそろっており、`undefined` そのものを値として持つ場合とも区別できる。

理由を呼び出し側に伝えるときは、`Result<A, E>` を使う。**型引数は、成功、失敗の順である。** `Either<E, A>` とは順が逆なので注意する。

```typescript
export const parseNumberR = (s: string): Result.Result<number, string> => {
  const n = parseInt(s, 10)
  return isNaN(n) ? Result.fail(`Cannot parse '${s}' as number`) : Result.succeed(n)
}
```

失敗の理由は、`Result.mapError` で、呼び出し側の言葉に置き換える。

```typescript
    return pipe(
      parseNumberR(yearStr),
      Result.mapError(() => `Can't parse start year from ${rawShow}`)
    )
```

`Option` と `Result` は、`Result.fromOption`（理由を足す）と `Result.getSuccess`（理由を捨てる）で行き来する。例外を投げる関数は、`Option.liftThrowable` や `Result.try` で値にする。

### 3.3 gen で逐次に書く

`flatMap` の入れ子は、`gen` と `yield*` で逐次コードのように書ける。`yield*` が `None`（`Result` では失敗）を受け取ると、そこで打ち切る。

```typescript
export const parseShow = (rawShow: string): Option.Option<TvShow> =>
  Option.gen(function* () {
    const title = yield* extractName(rawShow)
    const start = yield* pipe(
      extractYearStart(rawShow),
      Option.orElse(() => extractSingleYear(rawShow))
    )
    const end = yield* pipe(
      extractYearEnd(rawShow),
      Option.orElse(() => extractSingleYear(rawShow))
    )
    return createTvShow(title, start, end)
  })
```

`Option` を `Result` に替えても、同じ形で書ける。`orElse` は「左が失敗なら右を試す」フォールバックである。両方が失敗した場合は、後に試したほうの理由が残る。

### 3.4 エラーを集める

`gen` は、最初の失敗で止まる。**`Result.all` も、最初の失敗だけを返す。** 名前から全部の失敗が集まりそうに見えるので、注意する。

```typescript
export const validateUser = (
  username: string,
  email: string,
  age: number
): Result.Result<User, string> =>
  Result.all({
    username: validateUsername(username),
    email: validateEmail(email),
    age: validateAge(age),
  })
```

入力検証のように全部のエラーを返したいときは、合成を自分で書く。Zettai 版は、失敗の側を配列にした型と、`zipWith` を作った。

```typescript
export type Validation<A, E> = Result.Result<A, ReadonlyArray<E>>

const problemsOf = <A, E>(validation: Validation<A, E>): ReadonlyArray<E> =>
  Result.isFailure(validation) ? validation.failure : []

export const zipWith = <A, B, C, E>(
  left: Validation<A, E>,
  right: Validation<B, E>,
  combine: (a: A, b: B) => C
): Validation<C, E> =>
  Result.isSuccess(left) && Result.isSuccess(right)
    ? Result.succeed(combine(left.success, right.success))
    : Result.fail([...problemsOf(left), ...problemsOf(right)])
```

`Effect.validate` と、`Schema` の `errors: "all"` も比べたうえで、この版は自作を選んだ（ADR-065）。この型では、「失敗なら問題が 1 つ以上ある」ことまでは保証していない。

リストを処理するときの失敗の扱いは、戦略を選ぶ。

| 戦略 | 振る舞い | 書き方 |
| --- | --- | --- |
| Best-effort | 成功したものだけを返す | `Arr.map` と `Arr.getSomes` |
| All-or-nothing | 1 つでも失敗なら全体が失敗 | `Option.all`、`Result.all` |
| エラー収集 | すべての理由を返す | `Validation` と `zipWith` のように、自分で合成する |

```typescript
export const parseShowsBestEffort = (
  rawShows: readonly string[]
): readonly TvShow[] =>
  pipe(
    rawShows,
    Arr.map((rawShow) => parseShow(rawShow)),
    Arr.getSomes // None を除去して Some の値だけを抽出
  )
export const parseShowsAllOrNothing = (
  rawShows: readonly string[]
): Option.Option<readonly TvShow[]> =>
  Option.all(rawShows.map((rawShow) => parseShow(rawShow)))
```

### 3.5 判別共用体で ADT を作る

取りうる場合を限定した型（代数的データ型）は、2 通りで作れる。

**Effect の `Data.TaggedEnum`**（Grokking 版）は、生成の関数と `$match` が付く。`$match` は、場合の書き漏れが型エラーになる。

```typescript
export type YearsActive = Data.TaggedEnum<{
  StillActive: { readonly since: number }
  ActiveBetween: { readonly start: number; readonly end: number }
}>
export const YearsActive = Data.taggedEnum<YearsActive>()
```

```typescript
export const activeLength = (artist: Artist, currentYear: number): number =>
  YearsActive.$match(artist.yearsActive, {
    StillActive: ({ since }) => currentYear - since,
    ActiveBetween: ({ start, end }) => end - start,
  })
```

**素の判別共用体**（Zettai 版、ADR-061）は、`_tag` を持つインターフェースの和である。JSON に近い形で、ライブラリの型に依存しない。

```typescript
export type ToDoListEvent = ListCreated | ItemAdded | ItemStatusChanged | ListRenamed
```

素の共用体の網羅性は、**書き方に依存する。**

| 書き方 | 場合を足したとき |
| --- | --- |
| 戻り値の型を書いた関数の `switch`（`default` なし） | 型エラー（`TS2366`） |
| `Record<Failure, 400 \| 404>` のような対応表 | 型エラー（`TS2741`） |
| 戻り値が `void` か、型を推論に任せた関数の `switch` | **型検査を通る** |
| 三項演算子の「それ以外」、`default` 節 | **型検査を通る** |

`switch` には戻り値の型を書き、対応は `Record` で書く。lint の `switch-exhaustiveness-check` でも補える（9.6 節。三項演算子は止められない）。`Record` が止めるのは書き漏れだけで、値の中身の誤りは止めない。テストの側にも、場合を型で網羅する一覧を置く。

業務の失敗も、同じ形の共用体にする。

```typescript
export type ZettaiError = ListAlreadyExists | ListNotFound | ItemNotFound | InvalidTransition
```

どちらの形を選ぶかは、使いたい機能で決める。生成の関数と `$match`（`Data.TaggedEnum`）や、`Error` としてのスタックと `Effect.gen` の中で `yield*` だけで失敗にできること（`Data.TaggedError`）が要るなら Effect の型を使う。要らないなら素の型で足りる。`catchTag` は、どちらの形でも使える。

#### Brand: 同じ形の型を区別する

TypeScript は型を構造で比べるので、どちらも `string` の利用者名とリスト名は、取り違えても型検査を通る。Brand を付けると別の型になる。

```typescript
export type User = Brand.Branded<string, "User">
export type ListName = Brand.Branded<string, "ListName">
```

`Brand.nominal` は**検査をしない**。検査が要る型は、`Brand.make` で条件を書き、`Result` を返す生成だけを公開する。

```typescript
const dueDateBrand = Brand.make<DueDate>(
  (raw) => isRealDate(raw) || "実在する YYYY-MM-DD の日付ではありません"
)
```

```typescript
export const parseDueDate = (raw: string): Result.Result<DueDate, Brand.BrandError> =>
  dueDateBrand.result(raw)
```

日付の検査には、落とし穴がある。`Date` は、`2026-02-30` のような値を別の日として読むことがある。書き戻して比べる。

```typescript
const isRealDate = (raw: string): boolean => {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(raw)) return false
  const date = new Date(`${raw}T00:00:00Z`)
  // 2 月 30 日のような日付は、読めても別の日になることがあります。書き戻して比べます。
  return !Number.isNaN(date.getTime()) && date.toISOString().startsWith(raw)
}
```

Brand の区別は型検査の中だけにある。`as`、`JSON.parse` の戻り値（`any`）、`string` を受け取る関数への受け渡しで越えられる。外から値が入る境界では、必ず生成の関数を通す。

### 3.6 使い分け

| 状況 | 使うもの |
| --- | --- |
| 値がないことを、その場で扱う | `T \| undefined` と `??`、`?.` |
| 値がないことを、合成しながら扱う | `Option<A>` と `Option.gen` |
| 失敗の理由を呼び出し側に伝える | `Result<A, E>` |
| すべての検証エラーをまとめて返す | `Validation<A, E>` のような蓄積の合成 |
| 取りうる場合を限定して漏れを防ぐ | 判別共用体と、戻り値の型を書いた `switch`、`Record`、`$match` |
| 同じ形の値の取り違えを防ぐ | Brand |
| 実行を伴う処理の失敗 | `Effect<A, E>` の `E`（第 4 章） |

#### 型で運ぶ失敗と、運ばない失敗

`Effect` の失敗は 2 種類ある。型の `E` に現れる **型付きの失敗** と、型に現れない **defect** である。`Effect.fail` は型付きの失敗、`Effect.die` と `Effect.sync` の中の `throw` は defect になる。`Effect.catch` は defect を捕まえない。

Zettai 版は、**業務の上で起こりうる失敗だけを型で運び、保管の故障や実装の誤りは defect にする**（ADR-060）。想定外の失敗まで型に包むと、失敗をまとめて扱う 1 行が、実装の誤りまで業務の失敗と同じに扱う。逆に、業務の失敗を例外にすると、起こりうる失敗が型から読めない。

核の関数は `Result` を返し、実行を伴う境界は `Effect` を返す。2 つは `Effect.fromResult` でつなぐ（ADR-061）。

---

## 4. 副作用の管理

### 4.1 副作用を値として扱う

`Effect<A, E, R>` は「実行すると、`A` を返すか `E` で失敗し、`R` を必要とする処理」の **記述** である。作っただけでは何も起きず、`Effect.runPromise` などで実行したときに初めて動く。`Promise` は作った時点で動き始め、結果は 1 回分だけである。`Effect` は、実行するたびに動く。

| 型引数 | 意味 |
| --- | --- |
| `A` | 成功の値 |
| `E` | 型付きの失敗。`never` なら失敗しない |
| `R` | 実行に必要なサービスや寿命。`never` なら何も要らない |

```typescript
export const castTheDieImpure = (): number => Math.floor(Math.random() * 6) + 1
export const castTheDie: Effect.Effect<number> = Random.nextIntBetween(1, 6)
```

自前の `IO` 型は、どちらの出典も実装していない。

### 4.2 Effect.gen で合成する

合成は、`flatMap` の入れ子ではなく `Effect.gen` で逐次コードのように書く。

```typescript
export const castTheDieTwice: Effect.Effect<number> = Effect.gen(function* () {
  const first = yield* castTheDie
  const second = yield* castTheDie
  return first + second
})
```

`flatMap` では、失敗の型が和になる。

```typescript
export const flatMapEffect = <A, B, E, E2>(
  effect: Effect.Effect<A, E>,
  f: (a: A) => Effect.Effect<B, E2>
): Effect.Effect<B, E | E2> => effect.pipe(Effect.flatMap(f))
```

非同期の処理も同じ型になる。`Effect.all` は、指定しなければ順番に実行する（5.3 節）。

**`await effect` は、実行にならない。** `Effect` は `Promise` ではないので、`await` しても値がそのまま返るだけである。実行し忘れを道具がどこまで見つけるかは、次のとおりである（Zettai 版で `@effect/tsgo` の診断を確かめた結果）。

| 書き方 | 診断 `floatingEffect` |
| --- | --- |
| `Effect` を作って、文として捨てる | 止まる |
| `await effect` だけを書く | 止まる |
| 変数に入れて、使わない | **通る** |

実行されたことは、結果を確かめるテストで守る。

### 4.3 失敗とリトライ

例外を投げる処理は `Effect.try`、`reject` しうる `Promise` は `Effect.tryPromise` で、型付きの失敗にする。

```typescript
export const fromPromise = <A, E>(
  promise: () => Promise<A>,
  onRejected: (reason: unknown) => E
): Effect.Effect<A, E> =>
  Effect.tryPromise({ try: promise, catch: onRejected })
export const trySync = <A, E>(
  thunk: () => A,
  onThrow: (error: unknown) => E
): Effect.Effect<A, E> => Effect.try({ try: thunk, catch: onThrow })
```

`Effect.promise` は、`reject` を defect にする。「起こりうる失敗か、想定外か」で選ぶ（3.6 節）。

回復とリトライも、`Effect` を受け取って `Effect` を返す変換である。

```typescript
export const retry = <A, E>(
  action: Effect.Effect<A, E>,
  maxRetries: number
): Effect.Effect<A, E> => action.pipe(Effect.retry({ times: maxRetries }))
export const retryWithDefault = <A, E>(
  action: Effect.Effect<A, E>,
  maxRetries: number,
  defaultValue: A
): Effect.Effect<A> =>
  retry(action, maxRetries).pipe(Effect.orElseSucceed(() => defaultValue))
```

再試行の対象は型付きの失敗で、defect は再試行しない。間隔や回数の方針は `Schedule` で値として表せる。バックオフやジッタの使い方は、出典では扱っていない。

### 4.4 副作用を境界に寄せる

純粋な計算と副作用を分ける。次のスケジューリングでは、重なりの判定と空き時間の計算が純粋関数である。

```typescript
export const meetingsOverlap = (
  meeting1: MeetingTime,
  meeting2: MeetingTime
): boolean =>
  meeting1.startHour < meeting2.endHour &&
  meeting2.startHour < meeting1.endHour
```

予定の取得だけが `Effect` になる。失敗の理由は型に現れる。

```typescript
export const scheduledMeetings = (
  attendees: readonly string[]
): Effect.Effect<readonly MeetingTime[], CalendarNotFoundError> =>
  Effect.forEach(attendees, calendarEntriesApi).pipe(
    Effect.map((entries) => entries.flat())
  )
```

HTTP のアプリケーションは、要求から応答の `Effect` を返す関数にできる。型付きの失敗の引数がないので、**すべての失敗は、この型になる前に応答に変える必要がある。**

```typescript
export type App = (request: Request) => Effect.Effect<Response>
```

実行する呼び出し（`run*`）は、最も外側にだけ置く。

接続のように解放が必要な資源は、取得と解放を組にする。`acquireUseRelease` は、利用が成功しても、失敗しても、中断されても解放する。

```typescript
const withClient = <A, E>(pool: Pool, use: (client: PoolClient) => Effect.Effect<A, E>) =>
  Effect.acquireUseRelease(
    Effect.promise(() => pool.connect()),
    use,
    (client, exit) => Effect.sync(() => client.release(isBroken(exit)))
  )
```

寿命を呼び出し側に任せる場合は、`Effect.acquireRelease` を使う。この場合は型の `R` に `Scope` が現れ、`Effect.scoped` で範囲を決めないまま実行しようとすると型検査が止める。ただし、閉じない `Scope` を作ることは、型では止められない。

### 4.5 ストリーム: Stream

`Stream<A, E, R>` は、0 個以上の値を順に生み出す処理の記述である。必要な要素だけが評価されるので、無限のストリームも定義できる。

```typescript
export const naturals: Stream.Stream<number> = Stream.iterate(0, (n) => n + 1)
```

| 型 | 評価 | 副作用 | 向く場面 |
| --- | --- | --- | --- |
| `ReadonlyArray<A>` | 即時 | 持たない | メモリ上の有限の列 |
| `Stream<A, E, R>` | 遅延 | `Effect` を扱える | 無限の列、時間や I/O を伴う連続した値 |

```typescript
export const dieStream: Stream.Stream<number> = repeatEffect(castTheDie)
export const dieUntil = (target: number): Stream.Stream<number> =>
  dieStream.pipe(Stream.takeUntil((roll) => roll === target))
```

`Stream` も値なので、実行するたびに最初から動く。窓を使ったトレンド検出は、判定を純粋関数として切り出す。

```typescript
export const trending = (rates: readonly number[]): boolean =>
  rates.length > 1 && allAdjacent(rates, (p, c) => c > p)
```

Zettai 版は、要件がなかったので `Stream` を使っていない。

---

## 5. 並行処理

この章は、Grokking 版が中心である。Zettai 版は `Fiber` を使わず、並行の問題はデータベースのトランザクションで扱った（7.6 節）。

### 5.1 共有状態はアトミックに更新する

JavaScript は 1 つのスレッドで動くが、`await` をまたぐと、ほかの処理が割り込む。「読んで、待って、書く」の間に、ほかの更新が失われる。Effect では、共有状態を `Ref` に置き、`Ref.update` で読み取りと書き込みを一度に行う。

```typescript
export const storeCheckIn =
  (storedCheckIns: Ref.Ref<ReadonlyMap<string, number>>) =>
  (city: City): Effect.Effect<void> =>
    Ref.update(storedCheckIns, (map) =>
      new Map(map).set(city.name, (map.get(city.name) ?? 0) + 1)
    )
```

更新と同時に値を返したいときは、`Ref.modify` を使う。

```typescript
export const nextId = (counter: Ref.Ref<number>): Effect.Effect<string> =>
  Ref.modify(counter, (n) => [`id-${n}`, n + 1] as const)
```

アトミックなのは、1 回の `update` の中だけである。「読んで、なければ `Effect` を実行して、書く」全体は、アトミックではない。Grokking 版のキャッシュの `getOrCompute` は、同じキーを同時に求めると、計算が重なりうる。Zettai 版でも、読み取りに数ミリ秒の待ちを入れると、同じリストの作成が 2 件とも受け付けられた。

### 5.2 Fiber と寿命

`Effect.forkChild` は、処理を別の `Fiber`（軽量な実行の単位）で始める。子は親に紐づき、親が終わると中断される。

```typescript
export const runFor = <A, E>(
  task: Effect.Effect<A, E>,
  ms: number
): Effect.Effect<void> =>
  Effect.gen(function* () {
    const fiber = yield* Effect.forkChild(task)
    yield* Effect.sleep(ms)
    yield* Fiber.interrupt(fiber)
  })
```

寿命を `Scope` に紐づける場合は、`Effect.forkScoped` を使う。

2 つを `fork` して順に `join` する書き方は、後ろの処理が先に失敗しても、先の `join` が終わるまで失敗が伝わらない。失敗したら残りをすぐに中断したい場合は、次の節の `Effect.all` を使う。

### 5.3 並行して実行する

`Effect.all` と `Effect.forEach` は、`concurrency` で同時実行数を指定する。**指定しなければ、順番に実行する。** 1 つが失敗すると、残りは中断される。`Promise.all` は、失敗しても残りの処理を止めない。

```typescript
export const parSequence = <A, E, R>(
  effects: readonly Effect.Effect<A, E, R>[]
): Effect.Effect<readonly A[], E, R> =>
  Effect.all(effects, { concurrency: 'unbounded' })
export const parTraverse = <A, B, E, R>(
  items: readonly A[],
  f: (a: A) => Effect.Effect<B, E, R>
): Effect.Effect<readonly B[], E, R> =>
  Effect.forEach(items, (item) => f(item), { concurrency: 'unbounded' })
```

上限を数で指定するには、`{ concurrency }` に数を渡す。複数の呼び出し元にまたがる上限は、`Semaphore` で作る。

```typescript
export const parSequenceN = <A, E>(
  effects: readonly Effect.Effect<A, E>[],
  concurrency: number
): Effect.Effect<readonly A[], E> => Effect.all(effects, { concurrency })
```

並行して実行していることは、仮想時間で確かめられる。順番に実行すると 150 ミリ秒かかる 2 つの処理が、100 ミリ秒の経過で終わる。

```typescript
    it('parSequence は順序を保ち、並列に実行する', async () => {
      const effect = C.parSequence([after(100, 1), after(50, 2)])
      // 逐次実行なら 150ms 必要になる
      await expect(runWithTestClock(effect, 100)).resolves.toEqual([1, 2])
    })
```

### 5.4 競争・タイムアウト・キャンセル

| 目的 | 道具 |
| --- | --- |
| 最初に **完了** したものを採用する（失敗でも） | `Effect.raceFirst`、`Effect.raceAllFirst` |
| 最初に **成功** したものを採用する | `Effect.raceAll` |
| 時間で打ち切り、結果を `Option` にする | `Effect.timeoutOption` |
| 実行を止める | `Fiber.interrupt` |
| 一定の間隔で繰り返す | `Effect.repeat` と `Schedule.spaced` |

```typescript
export const timeout = <A, E>(
  effect: Effect.Effect<A, E>,
  ms: number
): Effect.Effect<Option.Option<A>, E> =>
  effect.pipe(Effect.timeoutOption(ms))
```

中断は、外の世界の処理を自動では止めない。`fetch` のような処理を止めるには、`AbortSignal` を渡す。データベースの問い合わせでは、Zettai 版の確認で、中断しても実行中の SQL の終了を待った。時間の上限は、呼び出される側の設定でも決める。

複数の共有状態をまとめて更新する仕組みや、CPU に負荷の高い処理を別のスレッドで実行する方法は、出典では扱っていない。

---

## 6. 代数構造の実用

モノイド・ファンクタ・モナド・アプリカティブ・プロファンクタは、これまでに使ってきた `reduce`、`map`、`flatMap`、合成の共通のパターンに付けた名前である。数学の用語を覚えることが目的ではなく、「この型にこの操作が使える」と見抜いて、合成の道具を選べるようにするために使う。

Zettai 版では、次の形で現れた。

| 構造 | 章 | TypeScript FP 版 |
| --- | --- | --- |
| モノイド | 5 | 自作（`andThen` と `identityTransition`） |
| ファンクタ | 7・8 | Effect にある（`Result.map`、`Effect.map`） |
| モナド | 9 | Effect にある（`flatMap` と `gen`） |
| アプリカティブ | 11 | 検証の蓄積を自作（`zipWith`） |
| プロファンクタ | 12 | 自作（`JsonCodec` の `dimap`） |

### 6.1 モノイドでイベントを畳み込む

イベントを固定すると、「状態を受け取り状態を返す関数」になる。この関数を値として扱い、合成と単位元を用意する。

```typescript
export type StateTransition = (state: ToDoListState) => ToDoListState

export const identityTransition: StateTransition = (state) => state

export const andThen =
  (first: StateTransition, next: StateTransition): StateTransition =>
  (state) =>
    next(first(state))
```

```typescript
export const transitionOfAll = (events: ReadonlyArray<ToDoListEvent>): StateTransition =>
  events.map(transitionOf).reduce(andThen, identityTransition)
```

この構造には 2 つの法則がある。

- 結合律: `andThen(andThen(a, b), c)` と `andThen(a, andThen(b, c))` の結果は同じである。
- 単位元: `identityTransition` を左または右につないでも結果は変わらない。

状態変換、合成、単位元がそろい、法則が成り立つ構造をモノイドと呼ぶ。関数どうしは比べられないので、生成した状態に適用して、結果を比べる。

```typescript
const sameOn = (left: StateTransition, right: StateTransition, history: History) => {
  const state = replay(history)
  expect(left(state)).toEqual(right(state))
}
```

**法則は、順序を固定しない。** `andThen` を逆の順に適用するように壊しても、結合律と単位元は成り立つ。それも別のモノイドだからである。「起きた順に適用する」ことは、単純な畳み込みと比べるテストで固定する。

```typescript
  it("composes the events in the order they happened", () => {
    fc.assert(
      fc.property(events, (history) => {
        expect(transitionOfAll(history)(emptyState)).toEqual(replay(history))
      }),
      { numRuns: TRIALS }
    )
  })
```

モノイドであることは、深い呼び出しの問題を解かない。合成した 1 つの関数は、呼び出すと合成の数だけ呼び出しが積み重なる。Zettai 版の確認では、1 万件に満たない件数で `RangeError` になった。実際の再生は、`events.reduce(apply, emptyState)` を使う。

### 6.2 ファンクタとモナドは Effect にある

`map` を持つ型がファンクタで、恒等則（何もしない関数を渡すと変わらない）と合成則（2 回の `map` は、合成した関数の 1 回の `map` と同じ）を満たす。

法則のテストは、**実装を引数にする** と、壊した実装にも同じ法則を当てられる。テストが何を見分けるかを確かめられる。

```typescript
type ResultMap = (
  self: Result.Result<number, string>,
  f: (n: number) => number
) => Result.Result<number, string>

const resultIdentity = (map: ResultMap) =>
  fc.property(outcome, (value) =>
    isDeepStrictEqual(
      map(value, (n) => n),
      value
    )
  )
```

| 壊した `map` | 恒等則 | 合成則 |
| --- | --- | --- |
| 成功の値に、関数を 2 回当てる | **通る** | 失敗する |
| 渡された関数を使わない | **通る** | **通る** |

2 行目は、`number` から `number` への関数だけで試した結果である。型を固定したテストでは、関数を無視する実装を見分けられない。

`Effect` の法則は、値を比べるだけでは足りない。**実行して、結果と、何が実行されたかの記録を比べる。** 元の `Effect` を 2 回実行する `map` は、結果だけを比べると法則を満たす。保存の処理なら、2 回保存することになる。

`map` に「`Effect` を返す関数」を渡すと、`Effect` が二重になる。内側を開けてつなぐのが `flatMap` で、`pure` に当たる `Effect.succeed` と合わせて、次の 3 つの法則を満たす構造がモナドである。

1. 左単位元: `flatMap(succeed(a), f)` は `f(a)` と同じ
2. 右単位元: `flatMap(m, succeed)` は `m` と同じ
3. 結合律: `flatMap(flatMap(m, f), g)` は `flatMap(m, (a) => flatMap(f(a), g))` と同じ

```typescript
const associativity = (bind: Bind, same: Same) =>
  fc.asyncProperty(value, step, step, step, async (n, f, g, h) =>
    same(
      await observe((log) => bind(bind(f.of(log)(n), g.of(log)), h.of(log))),
      await observe((log) => bind(f.of(log)(n), (m) => bind(g.of(log)(m), h.of(log))))
    )
  )
```

法則のテストは、「正しい実装である」ことの証明ではない。見分けられるのは、書いた生成器と比較の範囲だけである。

### 6.3 アプリカティブでバリデーションを合成する

`flatMap` の次の処理は **関数** で、前の結果がないと作れない。そのため、失敗すると後ろは実行できず、最初の失敗で止まる。3.4 節の `zipWith` は、右側も **出来上がった値** なので、両方の結果を調べて問題を集められる。

独立した入力の検証は、この合成でまとめる。どの入力の問題かは、`mapProblems` で付ける。

```typescript
export const validateRename = (
  rawUser: string,
  rawNewName: string
): Validation<{ readonly user: User; readonly newName: ListName }, InputProblem> =>
  zipWith(
    mapProblems(parseUser(rawUser), onField("user")),
    mapProblems(validateNewListName(rawNewName), onField("newName")),
    (user, newName) => ({ user, newName })
  )
```

検証が済んだ入力だけが、Brand の付いた値としてドメインのコマンドになる。ただし、**新しく入力する値の規則と、保存した値を読むときの条件は分ける。** 入力の規則を後から強めて読み出しにも掛けると、保存済みの値が読めなくなる。

Zettai 版は、結合性、値の保存、問題の順序を性質テストで確かめた。アプリカティブの法則のすべてではない。

### 6.4 プロファンクタで入力と出力の両方を変換する

書き込みと読み込みの両方向を持つ型は、書く側の入力を前の変換（反変）で、読んだ結果を後の変換（共変）で写せる。2 つを一度に行うのが `dimap` である。

```typescript
export interface JsonCodec<In, Out> {
  readonly encode: (value: In) => unknown
  readonly decode: (json: unknown) => Result.Result<Out, unknown>
}

export const dimap = <In, Out, In2, Out2>(
  codec: JsonCodec<In, Out>,
  pre: (value: In2) => In,
  post: (value: Out) => Out2
): JsonCodec<In2, Out2> => ({
  encode: (value) => codec.encode(pre(value)),
  decode: (json) => Result.map(codec.decode(json), post)
})
```

求められる法則は、何もしない関数を渡すと変わらないことと、2 回の `dimap` が合成した関数の 1 回と同じになることである。**法則を満たしても、書いて読むと元に戻るとは限らない。**

```typescript
  it("does not promise a round trip", () => {
    const lopsided = dimap(numbers, (n: number) => n + 1, id)

    expect(lopsided.decode(lopsided.encode(1))).toEqual(Result.succeed(2))
  })
```

往復は、別のテストで固定する（8.3 節）。なお、Zettai 版の本体のコードは `dimap` を使っていない。名前を付けても実装は賢くならない。法則が通ることだけが、名前の根拠である。

### 6.5 どの構造を選ぶか: 判断の手順

5 つの構造を「いつ選ぶか」で整理する。この節は、各章の内容から組み立てた。

| 構造 | 持つもの | 選ぶとき | 連載の章 |
| --- | --- | --- | --- |
| モノイド | 合成と単位元 | 同じ型のものを畳み込みたい | 5 |
| ファンクタ | `map` | 箱の中身だけを変えたい | 7・8 |
| アプリカティブ | `map` と合成（`zipWith`） | 独立な計算を合わせ、失敗を全部集めたい | 11 |
| モナド | `map` と `flatMap` と `succeed` | 前の結果を使って次を決めたい | 9・10 |
| プロファンクタ | `dimap` | 入力と出力の両方を変換したい | 12 |

```mermaid
flowchart TD
    Q1{入力と出力の両方を<br>変換する？} -->|はい| P[プロファンクタ<br>dimap]
    Q1 -->|いいえ| Q2{前の結果を使って<br>次を決める？}
    Q2 -->|はい| M[モナド<br>flatMap と gen]
    Q2 -->|いいえ| Q3{複数の結果を<br>合わせる？}
    Q3 -->|はい| Q4{失敗を全部<br>集めたい？}
    Q4 -->|はい| A[アプリカティブ<br>zipWith]
    Q4 -->|いいえ| M2[モナドでもよい]
    Q3 -->|いいえ| Q5{同じ型を<br>畳み込む？}
    Q5 -->|はい| MO[モノイド]
    Q5 -->|いいえ| F[ファンクタ<br>map]
```

上から順に確かめる。「強い」とは「できることが多い」という意味で、「偉い」という意味ではない。モナドは「前の結果を使う」能力を得た代わりに、失敗を全部集められない。`map` で足りるなら `map` を使う。

---

## 7. アーキテクチャ: 関数で組み立てる

この章のコードは、Zettai 版の最後の step（`zettai-step10-observability`）のものである。途中の章の記事には、後の章で形が変わったコードがある。

### 7.1 薄い縦串から始める

最初にウォーキングスケルトン（HTTP からドメイン、表示までを貫く最小の経路）を作り、外側の受入テストから内側へ進める。アプリケーションが `Request` を受け取る関数なら、大部分のテストはサーバーを起動せずに書ける。一方で、実際のサーバーを通る経路も 1 本は持つ。

```typescript
it("serves the items of a ToDo list over real HTTP", async () => {
  const history = createdWith("uberto", "book", "write chapter")
  const program = Effect.gen(function* () {
    const server = yield* serve(makeApp(makeHub(makeInMemoryStore(history))), 0)
    return yield* Effect.promise(() => send(server.port, "/todo/uberto/book"))
  })

  const response = await Effect.runPromise(Effect.scoped(program))

  expect(response.status).toBe(200)
  expect(response.contentType).toBe("text/html; charset=utf-8")
  expect(response.body).toContain("<li>write chapter</li>")
})
```

HTML は、タグ付きテンプレートで組み立て、文字列は必ずエスケープする。テンプレートが作った断片は、`#` の項目を持つクラスの値にして、同じ形のオブジェクトで代わりができないようにする。

### 7.2 依存は関数の型で表す

外部とのやり取りは、関数の型で表す。ハブ（ドメインの入口）が外に頼る操作を束ねて、引数で受け取る。

```typescript
export interface ToDoListPorts {
  readonly readListEvents: ListEventsReader
  readonly readUserEvents: UserEventsReader
  readonly update: EventUpdater
}
```

```typescript
export const makeHub = ({ readListEvents, readUserEvents, update }: ToDoListPorts): ToDoListHub => {
```

テストでは、同じ型の値に差し替えるだけでよい。

Effect には、依存を型の `R` に載せる仕組み（`Context.Service` と `Layer`）もある。**2 つの出典は、選び方が違う。**

| | 関数の引数（Zettai 版） | `Context.Service` と `Layer`（Grokking 版） |
| --- | --- | --- |
| 依存の宣言 | 普通の引数の型 | サービスの型と、`R` |
| 渡し忘れ | 型検査で止まる | 型検査で止まる（解決していない `R` が境界に達した場所で） |
| 組み立ての合成 | 関数呼び出し | `Layer` を積み重ねられる（例: キャッシュを重ねる） |
| 注意 | 依存が深いと、引数を中継する | 要求ごとに `Effect.provide(layer)` を呼ぶと、そのたびに組み立てられる |

```typescript
export class DataAccess extends Context.Service<DataAccess, DataAccessShape>()(
  'grokkingfp/DataAccess'
) {}
```

```typescript
export const cachedDataAccessLayer: Layer.Layer<DataAccess, never, DataAccess> =
  Layer.effect(DataAccess, Effect.flatMap(DataAccess, cachedDataAccess))
```

Zettai 版は、3 案を比べて関数の引数を選んだ（ADR-058）。ただし、**比べたのは依存が 1 つの場合だけである。** 依存の組み立てが大きくなった場合の優劣は、この比較からは言えない。依存の数が少なく浅いうちは引数で始め、中継が増える、実装の重ね合わせや寿命の管理を宣言的に書きたい、という事象が起きたら `Layer` を検討する。

### 7.3 状態をイベントの列として扱う（イベントソーシング）

現在の状態を直接更新せず、起きた事実（イベント）を追記し、状態はイベントの再生で導く。状態の更新は、戻り値の型を書いた `switch` で網羅した純粋関数になる。

```typescript
export const apply = (state: ToDoListState, event: ToDoListEvent): ToDoListState => {
  switch (event._tag) {
    case "ListCreated":
      return put(state, event.user, { listName: event.listName, items: [] })
    case "ItemAdded":
      // 作られていないリストへの追加は、状態を変えません。不正な履歴の拒否は、ここではしません。
      return Option.match(listIn(state, event.user, event.listName), {
        onNone: () => state,
        onSome: (list) => put(state, event.user, { ...list, items: [...list.items, event.item] })
      })
```

列全体の再生は、1 件の適用を `reduce` で繰り返すだけである。

```typescript
export const replay = (events: ReadonlyArray<ToDoListEvent>): ToDoListState =>
  events.reduce(apply, emptyState)
```

状態は、利用者ごとの入れ子の `Map` にする。

```typescript
export type ToDoListState = ReadonlyMap<User, ReadonlyMap<ListName, ToDoList>>
```

```typescript
const put = (state: ToDoListState, user: User, list: ToDoList): ToDoListState =>
  new Map(state).set(user, new Map(state.get(user)).set(list.listName, list))
```

**`Map` のキーに、オブジェクトや連結した文字列を使わない。** オブジェクトのキーは参照で比べられる。区切り文字で連結した文字列は、名前に区切り文字が含まれると衝突する。連結が必要なら（データベースのキーなど）、区切り文字をエスケープする。

### 7.4 コマンドを検証し、イベントを生成する

コマンド（意図）を、現在の状態に照らして検証し、成功すればイベントの列を返す。失敗は `Result` で表す。何も保存しない純粋な関数である。

```typescript
export type Decision = Result.Result<ReadonlyArray<ToDoListEvent>, ZettaiError>
```

```typescript
export const handle = (command: ToDoListCommand, state: ToDoListState): Decision => {
  switch (command._tag) {
    case "CreateToDoList":
      return create(command, state)
    case "AddToDoItem":
      return add(command, state)
    case "ChangeItemStatus":
      return changeStatus(command, state)
    case "RenameToDoList":
      return rename(command, state)
  }
}
```

| | コマンド | イベント |
| --- | --- | --- |
| 表すもの | 利用者の意図 | 起きた事実 |
| 名前 | 命令形（`CreateToDoList`） | 過去形（`ListCreated`） |
| 断れるか | 断れる | 断れない |

業務ルール（状態遷移の許可）は、データとして宣言する。キーを状態の型にした `Record` なので、状態を足して行を書き忘れると型エラーになる。

```typescript
const nextStatuses: Record<ToDoStatus, ReadonlyArray<ToDoStatus>> = {
  Todo: ["InProgress", "Done"],
  InProgress: ["Done", "Blocked"],
  Done: [],
  Blocked: ["InProgress"]
}

export const canTransitionTo = (from: ToDoStatus, to: ToDoStatus): boolean =>
  nextStatuses[from].includes(to)
```

ただし、足した状態の行を空にしても型は通る。Zettai 版では、テストの側にも状態を網羅する一覧を置いた。

名前の変更のように、1 つのコマンドが複数のイベントを生むこともある。

```typescript
        : Result.succeed([
            listRenamed(user, listName, newName),
            listCreated(user, newName),
            ...list.items.map((item) => itemAdded(user, newName, item))
          ])
```

核（コマンド、イベント、状態、判断、射影、検証）は、`Result` と `Option` を使い、`Effect` を読み込まない。この線は、import を調べるテストで固定する（9.5 節）。

### 7.5 コマンドと問い合わせの分離（CQRS）

書き込み（コマンド → イベント）と読み取り（イベント → 射影）を分ける。読み取り側は、状態を経由せず、イベントの列を画面の形に畳み込む純粋関数にする。

```typescript
export const projectRows = (
  user: User,
  events: ReadonlyArray<ToDoListEvent>
): ReadonlyArray<ToDoListRow> =>
  [...events.filter((event) => event.user === user).reduce(step, new Map())].map(toRow)
```

コマンドは対象のストリーム（利用者とリスト名の組のイベント列）だけを読む。Zettai 版は、射影を保存せず、読むたびに作る（ADR-062）。保存する場合は、更新の失敗と遅れの扱いが必要になる。イベントが増えた場合の時間は、測っていない。

状態から数えた結果と、射影の結果は、別の道筋である。2 つが一致することは、性質テストになる。

```typescript
  it("agree for every generated history", () => {
    fc.assert(
      fc.property(busyEvents, (history) => {
        expect(projectRows(uberto, history)).toEqual(rowsFromState(uberto, history))
      }),
      { numRuns: TRIALS }
    )
  })
```

### 7.6 永続化とトランザクション境界

イベントは追記だけする。`UPDATE` も `DELETE` もしない。Zettai 版は、`pg` を薄く包んだ（ADR-063）。

**`pg` の型引数は、実行時に何も検査しない。** データベースから読んだ行は、`Schema` で検査してからドメインの型にする。読めない行は、黙って捨てずに defect にする。

```typescript
const decodeRow = ({ event_type, payload }: EventRow): Effect.Effect<ToDoListEvent> =>
  Result.match(decodeEvent(event_type, payload), {
    onFailure: (cause) => Effect.die(new Error("保存された行を読めません", { cause })),
    onSuccess: (event) => Effect.succeed(event)
  })
```

トランザクションは、本体が成功した場合だけ確定し、失敗と中断では取り消す。

```typescript
const transaction = <A, E>(client: PoolClient, body: Effect.Effect<A, E>) =>
  Effect.acquireUseRelease(
    query(client, "BEGIN"),
    () => body,
    // 本体が成功した場合だけ確定します。失敗と中断は、取り消します。
    (_begin, exit) => Effect.asVoid(query(client, Exit.isSuccess(exit) ? "COMMIT" : "ROLLBACK"))
  )
```

借りた接続は、業務の失敗では返して使い続け、defect と中断では状態が分からないので捨てる。

```typescript
const isBroken = (exit: Exit.Exit<unknown, unknown>): boolean =>
  Exit.isFailure(exit) && (Cause.hasDies(exit.cause) || Cause.hasInterrupts(exit.cause))
```

**トランザクションに入れるだけでは、同時の更新を防げない。** 「読む → 判断する → 追記する」の間に、ほかのトランザクションが入りうる。Zettai 版は、ハブが **判断の関数を保管に渡し**、保管がロックから追記までをまとめて実行する（ADR-064）。

```typescript
export type Decide<E> = (
  history: ReadonlyArray<ToDoListEvent>
) => Result.Result<ReadonlyArray<ToDoListEvent>, E>

export type EventUpdater = <E>(
  streams: ReadonlyArray<StreamId>,
  decide: Decide<E>
) => Effect.Effect<ReadonlyArray<ToDoListEvent>, E>
```

ハブの書き込みは、1 行になる。

```typescript
    execute: (command) =>
      update(streamsFor(command), (history) => handle(command, replay(history))),
```

PostgreSQL の実装は、ストリームごとのアドバイザリロックを、読む前に取る。複数のロックは、いつも同じ順に取る。順が違うと、互いに相手を待って行き詰まる。

```typescript
const lockStreams = (client: PoolClient, entities: ReadonlyArray<string>) =>
  Effect.forEach(entities.toSorted(), (entity) => query(client, LOCK_STREAM, [entity]), {
    discard: true
  })
```

判断の関数は同期の純粋関数なので、**判断の途中で外の情報を読めない。** これが、この形の代償である。版番号を使う楽観ロックは、出典では試していない。

メモリの保管と PostgreSQL の保管には、**同じ契約のテスト** を当てる（8.2 節）。

### 7.7 監視は合成で足す

ログは、ビジネスのコードを変えずに、保管の操作とアプリケーションの関数を包んで足す。

```typescript
export const loggedApp =
  (app: App, logging: Logging): App =>
  (request) =>
    observed(logging, app(request), (finished, exit) => ({
      operation: "request",
      method: request.method,
      path: new URL(request.url).pathname,
      ...(Exit.isSuccess(exit) ? { status: exit.value.status } : {}),
      ...finished
    }))
```

`Effect.onExit` は、成功、失敗、中断のどれでも動き、本体の結果を変えない。ログの出力先の失敗は、本体に影響させない。

```typescript
const emit = (logging: Logging, record: LogRecord) =>
  Effect.sync(() => {
    logging.write(toLine(record))
  }).pipe(Effect.catchCause(() => Effect.void))
```

**型は、余分な項目を止めない。** ログの記録の型より多くの項目を持つオブジェクトは、そのまま渡せる。書き出す時点で、項目名で絞る。

```typescript
export const toLine = (record: LogRecord): string => JSON.stringify(record, FIELDS)
```

この絞り込みは名前しか見ないので、許した名前の項目に何が入るかは守らない。例外は、クラス名だけを残す。メッセージとスタックトレースには、機密が混ざりうる。

### 7.8 全体の形

依存は外から内へ向く。中心は純粋な関数で、`Effect` は境界に現れる。矢印は、読み込む向きである。

```mermaid
flowchart TD
    Main[起動の入口<br>組み立てて実行する] --> Web[web<br>要求を型にし、失敗を状態にする]
    Main --> Adapter[adapter<br>PostgreSQL、ログ、JSON]
    Main --> Application[application<br>メモリの保管、見本のイベント]
    Web --> Hub[ハブ<br>読み取り、判断、更新の順序]
    Hub --> Core[核<br>コマンド、イベント、状態、判断、射影、検証]
    Adapter --> Hub
    Adapter --> Core
    Adapter --> Web
    Application --> Hub
    Application --> Core
```

| 境界 | 型の約束 | 型の外で守るもの |
| --- | --- | --- |
| HTTP → ドメイン | 利用者名とリスト名は Brand 型 | 入力の文字列は、実行時に検査する |
| ハブ → 保管 | 判断の関数は `Result` を返す | 読み取りから追記までをまとめることは、実装と契約のテスト |
| データベース → ドメイン | イベントの種類ごとにデコーダが要る | 行の中身は、`Schema` で実行時に検査する |

**型は実行時に消えるので、外から値が入る境界には、実行時の検査が要る。** 出ていく境界（ログ）でも同じである。

> **このコードは、そのまま公開の環境に出せない。** 認証と認可、CSRF の対策、問い合わせとロックの待ちの時間の上限、スキーマの移行などは扱っていない。

---

## 8. テスト戦略

純粋関数は、入力を与えて出力を確かめるだけでテストできる。副作用は引数として外から渡し、テスト用に差し替える。そして、**テストは、わざと壊して失敗することを確かめるまで、何を守っているか分からない。**

### 8.1 失敗を型で返す

一部の取得に失敗しても処理を続ける場合は、失敗を捨てずに結果の値に残す。`Effect.result` は、型付きの失敗を `Result` にする。

```typescript
const itemsAndErrors = <A>(
  result: Result.Result<readonly A[], DataAccessError>
): { readonly items: readonly A[]; readonly errors: readonly string[] } =>
  Result.match(result, {
    onSuccess: (items) => ({ items, errors: [] }),
    onFailure: (error) => ({ items: [], errors: [error.message] }),
  })
```

テストは、成功の値だけでなく、残った理由も確かめる。

### 8.2 テスト用スタブと契約のテスト

外部への依存は型で受け取り、テストでは値で差し替える。失敗のシミュレーションも、値で書ける。

```typescript
const stubbed = <A>(
  items: readonly A[],
  limit: number,
  error: string | undefined
): Effect.Effect<readonly A[], DataAccessError> =>
  error === undefined
    ? Effect.succeed(items.slice(0, limit))
    : Effect.fail(new DataAccessError({ message: error }))
```

テスト用の実装と本番の実装が食い違うと、テストは意味を失う。Zettai 版は、**どの保管も満たすべき振る舞いを 1 つの関数にして**、メモリと PostgreSQL の両方に当てる。

```typescript
// どの保管も満たすべき振る舞いです。メモリと PostgreSQL に、同じものを当てます。
// emptyStore は、何も入っていない保管を作ります。
export const storeContract = (emptyStore: () => Promise<ToDoListPorts>) => {
```

PostgreSQL のテストは Testcontainers で実行し、Docker がない場合も省略しない（ADR-055）。

### 8.3 プロパティベーステスト

具体的な値の例ではなく、「どんな入力でも成り立つ性質」をテストする。[fast-check](https://fast-check.dev/) の `fc.property` と `Arbitrary` で入力を生成する。失敗すると、より単純な反例を探して報告する。

```typescript
it('combineSearchReports は結合律を満たす', () => {
  fc.assert(
    fc.property(report, report, report, (a, b, c) => {
      const combine = App.combineSearchReports
      expect(combine(combine(a, b), c)).toEqual(combine(a, combine(b, c)))
    })
  )
})
```

`fc.option` が生成するのは、値か `null` である。Effect の `Option` ではない。

**生成した値の分布も、テストする。** 目的の値を一度も生成しない生成器では、性質は何も確かめずに通る。Zettai 版では、完了した項目を持つイベント列を、生成器がまったく作らないことがあった。`fc.sample` で生成し、割合を確かめる。

```typescript
  it("is compared on histories that often have done items", () => {
    const samples = fc.sample(busyEvents, { numRuns: TRIALS, seed: 1 })

    const withDone = samples.filter((history) =>
      projectRows(uberto, history).some((each) => each.doneCount > 0)
    )

    expect(withDone.length).toBeGreaterThan(TRIALS / 5)
  })
```

変換の往復（書いて読むと元に戻る）は、実際と同じ経路を通して確かめる。

```typescript
          // 保存するときと同じく、JSON の文字列を経由します。
          const stored = JSON.parse(JSON.stringify(row)) as unknown

          expect(eventCodec.decode(stored)).toEqual(Result.succeed(event))
```

`number` は倍精度の浮動小数点数なので、`Number.MAX_SAFE_INTEGER` を超えると整数を正確に表せない。次の確認は書き下ろしである。

```typescript
// number は 2^53 を超えると整数を正確に表せない
assert.equal(Number.MAX_SAFE_INTEGER + 1, Number.MAX_SAFE_INTEGER + 2)
```

### 8.4 仮想時間

`Effect.sleep`、`Schedule`、タイムアウトは、Effect の `Clock` を通して時間を扱う。`TestClock` に差し替えると、実時間を待たずにテストできる。次のヘルパーは、対象を `Fiber` で起動し、時計を進めてから結果を待つ。

```typescript
export const runWithTestClock = <A, E>(
  effect: Effect.Effect<A, E>,
  ms: number
): Promise<A> =>
  Effect.runPromise(
    Effect.gen(function* () {
      const fiber = yield* Effect.forkChild(effect)
      yield* TestClock.adjust(ms)
      return yield* Fiber.join(fiber)
    }).pipe(Effect.provide(TestClock.layer()))
  )
```

対象を直接 `yield*` すると、時計を進める行に到達できず、終わらない。

### 8.5 型のテストと、テストの落とし穴

「この書き方は型エラーになる」ことは、`@ts-expect-error` で固定できる。エラーが起きなくなると、型検査が失敗する。

- **vitest は型を検査しない。** 型のテストも、テストのコードの型エラーも、型検査を別に実行しないと見つからない。型検査の対象にテストを含める。
- **`@ts-expect-error` は、Effect の診断を抑えない。** 診断には専用の除外コメント（`@effect-diagnostics-next-line floatingEffect:off`）を使う。
- 1 つの `@ts-expect-error` で 2 方向の取り違えを 1 行に書くと、片方の検査が抜ける。行を分ける。
- `Promise` を返す検査の `await` を忘れると、vitest が件数の行に全件成功と表示することがある。後から失敗した検査は「未処理のエラー」として別に表示される（Zettai 版の確認では、終了コードは 1 だった）。型検査は通るので、`no-floating-promises` で止める。
- 否定形だけのテスト（「含まないこと」）は、何もしない実装でも通る。具体例と組にする。

### 8.6 テストの種類

| テストの種類 | 確かめること | 道具 |
| --- | --- | --- |
| 例によるテスト | 代表的な入力での振る舞い | vitest の `expect` |
| 型のテスト | 型エラーになるべき書き方 | `@ts-expect-error` と型検査 |
| プロパティベーステスト | どんな入力でも成り立つ性質、法則、往復 | fast-check |
| 生成の分布のテスト | 性質が目的の入力を実際に試していること | `fc.sample` |
| スタブを使ったテスト | 副作用の失敗や組み合わせでの振る舞い | 引数や `Layer` で差し替える値 |
| 仮想時間のテスト | タイムアウト、繰り返し、並行の所要時間 | `TestClock` |
| 契約のテストと結合テスト | 実装を替えても同じ振る舞いであること | 同じテスト関数と Testcontainers |
| 境界のテスト | 層の依存の向き | import を調べるテスト |
| smoke | ビルドした出力が起動して応答すること | `node dist/smoke.js` |

部品が正しいことと、部品がつながっていることは、別に確かめる。Zettai 版では、起動の入口からログの組み込みを外しても、型検査、lint、テストがすべて通った。smoke は別の入口を実行していた。**本番の組み立てを通る smoke を用意する。**

---

## 9. 静的解析とルール設定

関数型の規約（書き換えをしない、失敗を値にする、核に副作用を持ち込まない）は、レビューだけに頼ると漏れる。TypeScript では、型検査、Effect の診断、lint を組み合わせて機械的に守らせる。

### 9.1 ツールの選び方

| ツール | 役割 |
| --- | --- |
| `tsc`（tsconfig の厳格化） | 型の誤り、添字の読み取りの扱い忘れなど |
| `@effect/tsgo`（TypeScript 6 以前は `@effect/language-service`） | 実行していない `Effect`、解決していない `R`、unstable な API の使用 |
| Oxlint（型情報あり） | 高速な lint。捨てた `Promise` など |
| ESLint と typescript-eslint | 型情報を使う多数のルール。AST のセレクタでカスタムルールを書ける |
| Biome | lint と整形をまとめた道具 |
| Prettier | 整形 |

**`tsc` だけでは、実行していない `Effect` を指摘しない。** Zettai 版は、着手前に 6 種類の壊れたコードを用意して、構成を比べた（ADR-054。Windows の開発機と、ごく小さいコードでの結果）。6 種類は、テストの型エラー、`R` の解決漏れ、文として捨てた `Effect`、`gen` の中の `yield*` 忘れ、`resolves` の `await` 忘れ、実行した `Promise` の破棄である。

| 案 | 構成 | 結果 | 合計の時間 |
| --- | --- | --- | --- |
| A | TypeScript 6.0.3、language-service、typescript-eslint、Prettier | 全部捕まえた | 10.8 秒 |
| **B（採用）** | TypeScript 7.0.2、`@effect/tsgo`、Oxlint、Prettier | 全部捕まえた | 4.6 秒 |
| C | TypeScript 7.0.2、Biome | 型検査と lint で 3 種類を見逃した。実行していない `Effect` の 2 種類は、テストでも見つからなかった | 3.7 秒 |

**版の制約に注意する。** typescript-eslint 8.74.0 が対応する TypeScript は `<6.1.0` である。推奨の構成（TypeScript 7）では、そのままは組み合わせられない。9.6 節の ESLint のルールは、TypeScript 6.0.3 で確かめた。TypeScript 7 のプロジェクトと同じ場所で ESLint 用の TypeScript 6 を併用する構成は、確かめていない。

### 9.2 tsconfig の設定

Zettai 版の実際の `tsconfig.base.json` である。

```json
{
  "compilerOptions": {
    "target": "es2023",
    "module": "nodenext",
    "strict": true,
    "exactOptionalPropertyTypes": true,
    "noUncheckedIndexedAccess": true,
    "verbatimModuleSyntax": true,
    "rewriteRelativeImportExtensions": true,
    "types": ["node"],
    "plugins": [{ "name": "@effect/language-service" }]
  }
}
```

| 設定 | ねらい |
| --- | --- |
| `strict` | `null` と `undefined` の扱い忘れ、暗黙の `any` などを止める |
| `noUncheckedIndexedAccess` | 添字とキーの読み取りを `T \| undefined` にする |
| `exactOptionalPropertyTypes` | 省略できる項目と、`undefined` を入れる項目を区別する |
| `verbatimModuleSyntax` | 型だけの import を `import type` で明示させる |
| `plugins` | Effect の診断を有効にする（診断は `@effect/tsgo` が実行する） |

Grokking 版は、`strict` に加えて `noUnusedLocals`、`noUnusedParameters`、`noImplicitReturns`、`noFallthroughCasesInSwitch` を有効にする。一方で、`exclude` にテストを入れているので、**そのままではテストの型を検査しない。** vitest は型を見ないので、テストを型検査の対象に含める（2026-11-28 に、テストを含めた型検査が成功することは確かめた）。

### 9.3 lint の設定

Zettai 版の実際の `.oxlintrc.json` である。明示したルールは 1 つだけである。

```json
{
  "plugins": ["typescript"],
  "rules": {
    "typescript/no-floating-promises": "error"
  },
  "ignorePatterns": ["**/node_modules/**", "**/dist/**", "**/coverage/**"]
}
```

実行は、型検査と lint を次のコマンドで行う。

```bash
effect-tsgo tsc -p tsconfig.json
effect-tsgo oxlint --type-aware
```

Oxlint の既定のルールがどこまで有効かは、確かめていない。関数型の規約を広く検査する設定は、9.6 節の ESLint の設定を参照する。9.6 節のルールを Oxlint で実現できるかは、確かめていない。

### 9.4 使うときの注意

| 注意 | 内容 |
| --- | --- |
| vitest は型を検査しない | テストが緑でも、型のテストは壊れうる。`check` に型検査を入れる |
| 素の `tsc` は、実行していない `Effect` を見逃す | `@effect/tsgo` か language-service の診断を使う |
| unstable な API | `effect-tsgo tsc` が `unstableApiUsage` として終了コード 1 にする。承認したものは除外コメントで外す。ファイル全体の除外は、ほかの unstable な使用も通す。除外コメントの置き場所は、機械では確かめられない |
| 版の固定 | `@effect/tsgo` は、対応する TypeScript の版が限られる。組で上げる |
| Oxlint の除外 | `.gitignore` に頼らず、設定ファイルに書く。`.gitignore` がない場所では `node_modules` まで検査した |
| Prettier とタグ付きテンプレート | タグ名を `html` にすると、Prettier が中身を HTML として整形し、出力に空白が増える。別の名前（`markup`）にする |

### 9.5 ツールを入れる前に、守りたいことを決める

Zettai 版は、**型検査とテストだけでは見つからない誤り**（実行していない `Effect`、捨てた `Promise`）を実測で確かめたうえで、診断と lint を `check` に入れた（ADR-054）。同じ題材の Kotlin 版は、静的解析を `check` に入れない決定をしている（[Kotlin 編](./関数型プログラミングガイド_Kotlin編.md) の 9.5 節）。道具の有無ではなく、**止めたい誤りが、ほかの手段で止まるか** で判断した結果が違う。

判断の流れは次のとおりである。

1. **止めたい誤りを、壊れたコードとして書く。**
2. **候補の構成で、どれを捕まえるかを確かめる。** 時間も測る。
3. **必要な段だけを `check` にする。** 型検査（診断を含む）、lint、整形の確認、テスト、smoke の 5 段である。
4. **実行時間の上限を決める。** Zettai 版は、step が増えて上限を超えたので、手元の `check`（最新の step）と CI の `check:all`（全部の step）に分けた。分けた代償（古い step の破損は CI で見つかる）も記録した。

汎用の lint ではなく、**テストとして規約を書く** 方法もある。Zettai 版は、核が `Effect` の型と核の外のファイルを読み込まないことを、import の文を調べるテストで固定した。

```typescript
const IMPORT = /\bimport\s+(?:type\s+)?([^"']*?)\s*from\s*["']([^"']+)["']/g
```

```typescript
describe("pure core", () => {
  it.each(CORE)("%s does not import the Effect type", (file) => {
    const offending = importsOf(file).filter(
      ({ names, from }) =>
        from.startsWith("effect") && (/\bEffect\b|\*/.test(names) || from !== "effect")
    )

    expect(offending).toEqual([])
  })
```

依存の向きはこれで守れる。しかし、**読み込まずに使える `console`、`Date`、`Math.random`、`fetch` は見つからない。** 動的な読み込みも対象外である。この隙間は、次の節のルールで一部を埋められる。

### 9.6 関数型ルールのカスタム ESLint ルール

標準ルールで表せない規約は、ESLint の `no-restricted-syntax` で書ける。構文木（AST）に対するセレクタと、メッセージを指定するだけで、プラグインを作らずに済む。型情報が要る規約には、typescript-eslint の標準ルールを使う。

この節の設定と確認用コードは、**出典にはなく、このガイドのために書き下ろした。**

> **検証状況**: ESLint 10.16.0、typescript-eslint 8.74.0、TypeScript 6.0.3、effect 4.1.6 で実行して確認した（2026-11-28、Windows、Node 22）。下の「ルールの確認」の期待件数と一致した。確認は使い捨ての作業用ディレクトリで行ったもので、このリポジトリのサンプルの `check` には組み込んでいない。ほかの版では、先に「ルールの確認」の手順で確かめること。

#### ルール一覧

| 章 | ルール | 検出するもの | 根拠となる規約 |
| --- | --- | --- | --- |
| 1 基礎 | `NoModuleLet`、`no-var` | モジュールの直下の `let`、`var`（関数内のローカルな `let` は許す） | 状態を持たせず、値を変換する（1.3 節） |
| 1 基礎 | `NoMutableClassField` | `readonly` のないクラスのフィールドと、コンストラクタ引数のプロパティ | 同上 |
| 2 関数型スタイル | `NoMutableProperty` | インターフェースと型の、`readonly` のない項目 | 値は不変にする（2.1 節） |
| 2 関数型スタイル | `NoMutableCollectionType` | `readonly` のない `T[]`、`Array`、`Map`、`Set` の型注釈 | 可変なコレクションを共有しない（2.1 節） |
| 2 関数型スタイル | `NoMutatingMethod` | `push`、`splice`、`sort` などの呼び出し | 新しい配列を作る（2.1 節） |
| 2 関数型スタイル | `NoMemberAssignment` | 項目や要素への代入、`++`、`delete`（`this` への代入は許す） | 同上 |
| 2 関数型スタイル | `NoReduceWithoutInitial` | 引数が 1 つの `reduce` | 空の配列で例外になる（2.3 節） |
| 2・3 章 | `NoNestedFlatMap` | `flatMap` に渡す関数の中の `flatMap` | `gen` で平らに書く（2.5 節、3.3 節） |
| 3 型で表すエラー | `no-non-null-assertion`、`no-explicit-any`、`consistent-type-assertions` | `!`、`any`、型アサーション（`as const` は許される） | 型検査を言い張りで越えない（3.1 節、3.5 節） |
| 3 型で表すエラー | `prefer-nullish-coalescing` | `??` で書くべき `\|\|` | `0` や空文字列を失わない（3.1 節） |
| 3 型で表すエラー | `NoThrow` | `throw` 文 | 失敗は戻り値の型で表す（第 3 章） |
| 3 型で表すエラー | `switch-exhaustiveness-check` | 場合を書き漏らした `switch`（`default` があっても） | 網羅する（3.5 節） |
| 4 副作用の管理 | `NoHiddenInput` | 核での時計、乱数、`crypto`、`console`、`fetch` | 隠れた入力と副作用を核に入れない（1.2 節） |
| 4 副作用の管理 | `NoRunInCore` | 核での `Effect.run*` | 実行は境界で行う（4.4 節） |
| 4 副作用の管理 | `no-floating-promises`、`await-thenable` | 捨てた `Promise`、`Promise` でない値への `await`（`await effect` を含む） | 実行忘れを防ぐ（4.2 節） |
| 5 並行処理 | `NoRawConcurrency` | `Promise.all`、`allSettled`、`race`、`any` | `Effect.all` で同時実行数と中断を扱う（5.3 節） |
| 5 並行処理、8 テスト戦略 | `NoTimer` | `setTimeout`、`setInterval` | `Effect.sleep` と `TestClock` を使う（8.4 節） |
| 8 テスト戦略 | `NoFocusedTest` | `it.only` などの消し忘れ | 一部のテストだけで緑にしない |

第 6 章の法則と、第 7 章の依存の向きは、構文の検査では表せない。法則はプロパティテスト、依存の向きは境界のテスト（9.5 節）で守る。

#### 設定

`eslint.config.mjs` に書く。核は `src/domain` とする。

```javascript
import tseslint from "typescript-eslint"

const rule = (name, selector, message) => ({ selector, message: `[${name}] ${message}` })

// どの層にも適用する規約
const everywhere = [
  rule(
    "NoModuleLet",
    "Program > VariableDeclaration[kind='let'], Program > ExportNamedDeclaration > VariableDeclaration[kind='let']",
    "モジュールの状態は const にし、書き換えではなく新しい値を作る"
  ),
  rule(
    "NoMutableClassField",
    "PropertyDefinition[readonly=false], TSParameterProperty[readonly=false]",
    "クラスのフィールドは readonly にする"
  ),
  rule("NoMutableProperty", "TSPropertySignature[readonly=false]", "型の項目は readonly にする"),
  rule(
    "NoMutableCollectionType",
    ":not(TSTypeOperator[operator='readonly']) > TSArrayType, TSTypeReference[typeName.name=/^(Array|Map|Set)$/]",
    "ReadonlyArray、ReadonlyMap、ReadonlySet を使う"
  ),
  rule(
    "NoMutatingMethod",
    "CallExpression[callee.object.name!=/^(Arr|Order)$/][callee.property.name=/^(push|pop|shift|unshift|splice|sort|reverse|fill|copyWithin)$/]",
    "配列を書き換えず、新しい配列を作る"
  ),
  rule(
    "NoMemberAssignment",
    "AssignmentExpression[left.type='MemberExpression'][left.object.type!='ThisExpression'], UpdateExpression[argument.type='MemberExpression'], UnaryExpression[operator='delete']",
    "オブジェクトを書き換えず、新しい値を作る"
  ),
  rule(
    "NoReduceWithoutInitial",
    "CallExpression[callee.property.name=/^reduce(Right)?$/][arguments.length=1]",
    "reduce には初期値を渡す"
  ),
  rule("NoThrow", "ThrowStatement", "失敗は Result などの戻り値の型で表す"),
  rule(
    "NoRawConcurrency",
    "CallExpression[callee.object.name='Promise'][callee.property.name=/^(all|allSettled|race|any)$/]",
    "Effect.all や Effect.forEach を使い、同時実行数と中断を指定する"
  ),
  rule("NoTimer", "CallExpression[callee.name=/^(setTimeout|setInterval)$/]", "Effect.sleep を使う"),
  rule(
    "NoNestedFlatMap",
    "CallExpression[callee.property.name='flatMap'] > ArrowFunctionExpression CallExpression[callee.property.name='flatMap']",
    "flatMap の入れ子は gen で平らに書く"
  )
]

// 核（src/domain）だけに適用する規約
const coreOnly = [
  rule(
    "NoHiddenInput",
    [
      "CallExpression[callee.object.name='Date'][callee.property.name='now']",
      "NewExpression[callee.name='Date'][arguments.length=0]",
      "CallExpression[callee.object.name='Math'][callee.property.name='random']",
      "CallExpression[callee.object.name='crypto']",
      "CallExpression[callee.object.name='console']",
      "CallExpression[callee.name='fetch']"
    ].join(", "),
    "時計、乱数、識別子の生成、標準出力、通信は引数で外から受け取る"
  ),
  rule("NoRunInCore", "CallExpression[callee.object.name='Effect'][callee.property.name=/^run/]", "実行は境界でだけ行う")
]

export default tseslint.config(
  {
    files: ["**/*.ts"],
    languageOptions: {
      parser: tseslint.parser,
      parserOptions: { projectService: true, tsconfigRootDir: import.meta.dirname }
    },
    plugins: { "@typescript-eslint": tseslint.plugin },
    rules: {
      "no-var": "error",
      "no-restricted-syntax": ["error", ...everywhere],
      "@typescript-eslint/no-non-null-assertion": "error",
      "@typescript-eslint/no-explicit-any": "error",
      "@typescript-eslint/consistent-type-assertions": ["error", { assertionStyle: "never" }],
      "@typescript-eslint/prefer-nullish-coalescing": "error",
      "@typescript-eslint/switch-exhaustiveness-check": "error",
      "@typescript-eslint/no-floating-promises": "error",
      "@typescript-eslint/await-thenable": "error"
    }
  },
  {
    // 同じルール名の設定は後のものが置き換えるので、共通の規約も並べ直す
    files: ["src/domain/**/*.ts"],
    rules: { "no-restricted-syntax": ["error", ...everywhere, ...coreOnly] }
  },
  {
    files: ["test/**/*.ts"],
    rules: {
      "no-restricted-syntax": [
        "error",
        ...everywhere,
        rule("NoFocusedTest", "CallExpression[callee.object.name=/^(it|test|describe)$/][callee.property.name='only']", ".only を残さない")
      ]
    }
  }
)
```

**flat config では、同じルール名の設定は結合されず、後のものが置き換える。** 層ごとに `no-restricted-syntax` を書くときは、共通の規約も並べ直す。並べ直さないと、核で共通の規約が消える。

#### セレクタの読み方

| 式 | 意味 |
| --- | --- |
| `Program > VariableDeclaration[kind='let']` | ファイルの直下にある `let` の宣言（`>` は直接の子） |
| `PropertyDefinition[readonly=false]` | `readonly` のないクラスのフィールド |
| `:not(TSTypeOperator[operator='readonly']) > TSArrayType` | 親が `readonly` の型演算子ではない配列型 |
| `[callee.property.name=/正規表現/]` | 呼び出すメソッド名が、正規表現に合う |
| `[callee.object.name!=/^(Arr\|Order)$/]` | 呼び出しの対象の名前が、`Arr` と `Order` ではない。Effect の `Arr.sort` は書き換えないので除く |
| `[left.object.type!='ThisExpression']` | 代入先が `this` の項目ではない。コンストラクタの初期化を許すため。コンストラクタの外の `this` への代入は、`readonly` のフィールドなら型検査が止める |
| `CallExpression[...flatMap] > ArrowFunctionExpression CallExpression[...flatMap]` | `flatMap` に直接渡した関数の中の `flatMap`。`xs.flatMap(f).flatMap(g)` のような直列は含まない |

#### ルールの確認

ルールは、使い始める前にテストファーストで確かめる。違反するコードの行に `// expect: ルール名` を書き、期待どおりの行だけが報告されることを見る。確認用の `tsconfig.json` は、`strict` と `noUncheckedIndexedAccess` を有効にし、`lib` に `es2023` と `dom` を指定した。

`src/domain/violations.ts`（違反するコード。型検査は通る）:

```typescript
import { Effect } from "effect"

export let counter = 0 // expect: NoModuleLet
export var legacy = 0 // expect: no-var

export class Cart {
  items: ReadonlyArray<string> = [] // expect: NoMutableClassField
  constructor(private name: string) {} // expect: NoMutableClassField
}

export interface Item {
  title: string // expect: NoMutableProperty
}

export const add = (items: string[]): number => items.length // expect: NoMutableCollectionType
export const size = (index: Map<string, number>): number => index.size // expect: NoMutableCollectionType

export const mutate = (xs: ReadonlyArray<number>, ys: { readonly list: Array<number> }) => { // expect: NoMutableCollectionType
  ys.list.push(1) // expect: NoMutatingMethod
  return xs
}

export const assign = (state: { count: number }) => { // expect: NoMutableProperty
  state.count = 1 // expect: NoMemberAssignment
  state.count++ // expect: NoMemberAssignment
}

export const biggest = (xs: ReadonlyArray<number>) => xs.reduce((a, b) => (a > b ? a : b)) // expect: NoReduceWithoutInitial

export const first = (xs: ReadonlyArray<string>) => xs[0]! // expect: @typescript-eslint/no-non-null-assertion
export const loose = (x: any): unknown => x // expect: @typescript-eslint/no-explicit-any
export const cast = (x: unknown) => x as string // expect: @typescript-eslint/consistent-type-assertions
export const orTen = (n: number | undefined) => n || 10 // expect: @typescript-eslint/prefer-nullish-coalescing

export const fail = (): never => {
  throw new Error("boom") // expect: NoThrow
}

export type Event = { readonly _tag: "Created" } | { readonly _tag: "Added" }
export const label = (event: Event) => {
  switch (event._tag) { // expect: @typescript-eslint/switch-exhaustiveness-check
    case "Created":
      return "c"
    default:
      return "other"
  }
}

export const now = (): number => Date.now() // expect: NoHiddenInput
export const today = () => new Date() // expect: NoHiddenInput
export const dice = (): number => Math.random() // expect: NoHiddenInput
export const id = (): string => crypto.randomUUID() // expect: NoHiddenInput
export const log = (message: string): void => console.log(message) // expect: NoHiddenInput
export const send = () => fetch("https://example.invalid") // expect: NoHiddenInput

export const run = () => Effect.runSync(Effect.succeed(1)) // expect: NoRunInCore

export const save = async (): Promise<void> => {}
export const forget = (): void => {
  save() // expect: @typescript-eslint/no-floating-promises
}
export const awaitEffect = async () => await Effect.succeed(1) // expect: @typescript-eslint/await-thenable

export const both = () => Promise.all([save(), save()]) // expect: NoRawConcurrency
export const nap = () => setTimeout(() => {}, 10) // expect: NoTimer

export const nested = (xs: ReadonlyArray<number>) =>
  xs.flatMap((x) => [x].flatMap((y) => [y])) // expect: NoNestedFlatMap
```

`src/domain/conforming.ts`（報告されてはいけないコード）:

```typescript
import { Array as Arr, Effect, Order, pipe } from "effect"

export const limit = 10

export const count = (words: ReadonlyArray<string>): number => {
  let total = 0
  for (const word of words) total += word.length
  return total
}

export class Name {
  readonly value: string
  constructor(value: string) {
    this.value = value
  }
}

export interface Item {
  readonly title: string
  readonly tags: readonly string[]
  readonly index: ReadonlyMap<string, number>
}

export const sorted = (xs: ReadonlyArray<number>) => xs.toSorted((a, b) => a - b)
export const sortedByEffect = (xs: ReadonlyArray<number>) => Arr.sort(xs, Order.Number)
export const reversed = (xs: ReadonlyArray<number>) => Arr.reverse(xs)
export const added = (xs: ReadonlyArray<number>, x: number): ReadonlyArray<number> => [...xs, x]
export const replaced = (xs: ReadonlyArray<number>) => xs.with(0, 1)

export const sum = (xs: ReadonlyArray<number>) => xs.reduce((a, b) => a + b, 0)
export const sumEffect = (xs: ReadonlyArray<number>) => pipe(xs, Arr.reduce(0, (a, b) => a + b))

export const first = (xs: ReadonlyArray<string>) => xs[0] ?? ""
export const colors = ["red", "green"] as const
export const orTen = (n: number | undefined) => n ?? 10

export type Event = { readonly _tag: "Created" } | { readonly _tag: "Added" }
export const label = (event: Event): string => {
  switch (event._tag) {
    case "Created":
      return "c"
    case "Added":
      return "a"
  }
}

export const timestamp = (clock: () => number) => clock()
export const parsedDate = (text: string) => new Date(text)

export const program = Effect.succeed(1)
export const all = Effect.all([program, program], { concurrency: 2 })

export const chained = (xs: ReadonlyArray<number>) =>
  xs.flatMap((x) => [x]).flatMap((y) => [y])
```

層ごとの適用を確かめるため、核の外のファイルと、テストのファイルも用意する。

`src/adapter/boundary.ts`:

```typescript
import { Effect } from "effect"

// 核の外では、時計・標準出力・run* を許します。
export const main = () => Effect.runPromise(Effect.sync(() => console.log(Date.now())))
export const fail = (): never => {
  throw new Error("boundary") // expect: NoThrow
}
```

`test/focus.test.ts`:

```typescript
declare const it: { (name: string, body: () => void): void; only(name: string, body: () => void): void }
it.only("focused", () => {}) // expect: NoFocusedTest
it("normal", () => {})
```

```bash
npx tsc -p tsconfig.json
npx eslint src test
```

期待する結果は、33 件である。内訳は、`violations.ts` が 31 件（`// expect:` を書いた行に 1 件ずつ）、`boundary.ts` が 1 件（`NoThrow`）、`focus.test.ts` が 1 件（`NoFocusedTest`）で、`conforming.ts` は 0 件である。実行して、行とルール名がすべて一致することを確かめた。最初に書いたセレクタは、`conforming.ts` のコンストラクタの `this.value = value` を誤って報告したため、`this` への代入を除く条件を足した。

#### 境界のケースと見逃し

構文の検査は、書き方を変えると見逃す。追加で確かめた結果は次のとおりである。

| コード | 結果 |
| --- | --- |
| `Effect.log("x")` を作って、文として捨てる | **報告されない。** `Effect` は `Promise` ではないので、`no-floating-promises` の対象外である。`@effect/tsgo` の `floatingEffect` で止める |
| 戻り値を使わずに `await Effect.succeed(1)` | `await-thenable` が報告する |
| `const random = Math.random` と別名にしてから呼ぶ | 報告されない |
| `const { now } = Date` と取り出してから呼ぶ | 報告されない |
| `Date()` を関数として呼ぶ | 報告されない |
| `globalThis.console.log("x")` | 報告されない |
| `q["push"](1)` のように角括弧で呼ぶ | 報告されない |
| 配列でないオブジェクトの `push` メソッド | 報告される（誤検出） |
| `type Names = string[]` | 定義の行は報告される。`Names` を使う行は報告されない |
| `readonly` のないタプル `[string, number]` | 報告されない |
| `Record<string, number>` への `Object.assign` | 報告されない |
| 型を推論に任せた可変な配列、`new Map<string, number>()` | 報告されない |
| `new Map(m)` の写しへの `set` | 報告されない |
| 関数内の `let` と `n += 1` | 報告されない（意図して許している） |
| `<string>x` の形の型アサーション | `consistent-type-assertions` が報告する |
| 中身を確かめない型述語（`x is string` で常に `true`） | 報告されない |
| 三項演算子で「それ以外」を扱う | 報告されない |
| 変数に入れて使わない `Promise` | 報告されない |
| `pipe` の中で入れ子にした `Result.flatMap` | `NoNestedFlatMap` が報告する |
| `\|\|` の左辺が `string \| undefined` | `prefer-nullish-coalescing` が報告する |

**名前で判断するルールは、名前を変えれば越えられる。** ルールは、うっかりを止める道具であり、意図した回避を防ぐ道具ではない。

#### Zettai の実装に適用した結果

導入の前に、違反の件数を数える。Zettai 版の最後の step の写し（`src` と `test` の 73 ファイル）に、上の設定を適用した結果は次のとおりである。コードは直していない。

| 場所 | 件数 | 主な内容 |
| --- | --- | --- |
| 核（`src/domain`） | 0 | |
| 核の外の `src` | 4 | メモリの保管の `push`（意図した可変の状態）、HTTP サーバーの接続の 3 件 |
| `test` | 48 | 受け入れ経路の `throw`、呼び出しを記録する配列の `push` など |

核は規約を満たしていた。違反は、境界とテストに集まった。テストには、記録のための可変の配列のように、意図した書き換えがある。**テストと境界では、一部のルールを外す設定を分けるのが現実的である。** どのルールを外すかは、件数と内容を見て決める。

#### 導入の進め方

1. まず違反の件数を数える。
2. 核から適用する。件数が多いルールは、新しいコードだけに適用する。
3. 境界とテストは、設定の層を分けて、必要なルールだけにする。
4. ルールを増やすのは、同じ指摘をレビューで繰り返したときに限る。
5. Effect の実行忘れは、ESLint ではなく Effect の診断で止める。

---

## 10. 判断の指針

### 10.1 自前の抽象か、ライブラリか

Zettai 版は、ライブラリに任せる範囲を章ごとに決めた。

| 対象 | 最後の形 |
| --- | --- |
| 副作用の値、型付きの失敗、資源の寿命 | Effect の `Effect`、`Result`、`acquireRelease` |
| 保存した行の検査 | Effect の `Schema` |
| Brand、あるかないかの値 | Effect の `Brand`、`Option` |
| 依存の注入 | 自作（関数の引数） |
| モノイド、検証の蓄積、`dimap`、ログの形 | 自作 |
| HTTP と SQL | `node:http` と `pg` を薄く包む（unstable な API を避けた） |

**使わないことも、設計の一部である。** `Context.Service` と `Layer`、`Fiber`、`Stream`、`Effect.log` は、要件がないか、守りたいものを固定できなかったので使わなかった。

Effect を使う場合は、版の扱いを先に決める。Zettai 版は、版を固定し、stable な API を原則にして、unstable な API は代替と比べて承認したものだけを adapter に閉じ込める（ADR-053）。unstable な API は、minor リリースで壊れる変更が入りうる。

### 10.2 落とし穴

型が守る所と、規約とテストに残る所を分けて考える。

| 対象 | 型が守る所 | 規約とテストに残る所 |
| --- | --- | --- |
| エラー | 型付きの失敗の扱い忘れ、`Record` の対応の抜け | 失敗と defect の線、網羅される書き方を選ぶこと |
| 依存と資源 | `Scope` の解決忘れ、引数の渡し忘れ | 正しい実装を渡すこと、起動の組み立て |
| 副作用 | `Effect` を返す関数と返さない関数の区別 | 核を純粋に保つこと、実行し忘れの一部 |
| データ | Brand の取り違え、`readonly` の項目への直接の代入 | 境界の検査、緩い型を通した書き換え、余分な項目 |
| 時間と並行 | Zettai 版の型では表していない | トランザクションとロック、実際のデータベースを使うテスト |
| 法則 | 関数の型の形 | 結合律、ファンクタ則、モナド則、`dimap` 則の性質テスト |

| 落とし穴 | 対処 |
| --- | --- |
| `readonly` を不変の保証だと思う | 型の上の約束で浅い。可変な参照を共有しない（2.1 節） |
| `\|\|` でフォールバックする | `??` を使う（3.1 節） |
| 初期値のない `reduce` | 初期値を渡す。結果がないことは型で表す（2.3 節） |
| `Result.all` が全部の失敗を集めると思う | 最初の失敗だけである。蓄積は自分で合成する（3.4 節） |
| 同じ形の型が混ざる | Brand を使い、外の値は生成の関数を通す（3.5 節） |
| 戻り値の型のない `switch`、三項の「それ以外」 | 戻り値の型と `Record` で書く（3.5 節） |
| `Date` が実在しない日付を受け付ける | 書き戻して比べる（3.5 節） |
| `await effect` で実行したと思う | `run*` で実行し、結果をテストする（4.2 節） |
| `Effect.promise` の失敗を捕まえようとする | defect になる。起こりうる失敗は `tryPromise`（4.3 節） |
| `Effect.all` が並行に実行すると思う | `concurrency` を指定する（5.3 節） |
| 「読んで、待って、書く」で更新する | `Ref.update` か、データベースのロックを使う（5.1 節、7.6 節） |
| `Map` のキーに、オブジェクトや連結文字列を使う | 入れ子の `Map` にする。連結するならエスケープする（7.3 節） |
| データベースの行を型引数で信じる | 実行時に検査する（7.6 節） |
| トランザクションだけで同時更新を防げると思う | 読む前に、整列した順でロックする（7.6 節） |
| ログの型が余分な項目を止めると思う | 書き出す時点で項目を絞る（7.7 節） |
| vitest の緑を型の保証だと思う | 型検査を `check` に入れ、テストも対象にする（8.5 節） |
| 性質テストが通れば十分だと思う | 生成の分布を確かめ、壊して落ちることを確かめる（8.3 節） |
| 法則が順序や往復も保証すると思う | 別のテストで固定する（6.1 節、6.4 節） |

**壊して確かめる。** Zettai 版は、わざと実装を壊して、型検査とテストのどれが失敗するかを確かめ続けた。読み取りの順序の指定を消しても、接続を捨てるように壊しても、テストが通ったことがある。型検査もテストも、書いた範囲しか確かめない。

### 10.3 導入の順序

一度にすべてを取り入れる必要はない。効果が大きく、リスクの小さい順に進める。この順序は、出典の各章から組み立てた。

1. `strict` と `noUncheckedIndexedAccess` を有効にし、テストも型検査する。
2. `const`、`readonly`、新しい値を作る書き方にする。
3. 副作用のある処理と純粋な計算を、別の関数に分ける。時計や乱数は引数で渡す。
4. 取りうる場合を判別共用体にし、戻り値の型を書いた `switch` で扱う。失敗を `Option` や `Result` で返す。外の値は境界で検査して Brand を付ける。
5. 副作用を `Effect` にして境界に寄せる。同時に、Effect の診断と `no-floating-promises` を入れる。
6. 核の規約を、lint のルールか境界のテストで固定する。
7. 状態の更新をイベントの列にする設計は、変更の履歴が価値を持つ領域に限って検討する。

---

## 11. 参考資料

- Grokking Functional Programming TypeScript 版: 純粋関数から並行処理、テストまでを章立てで学ぶ記事（出典）。公開サイトへのリンクは [記事](../article/index.md) にある
- Zettai TypeScript FP 版（From Objects to Functions 演習）: ToDo アプリを題材に、HTTP、ドメインモデリング、イベントソーシング、関数型エラーハンドリングまでを実装する連載（出典）
- 設計と静的解析の節の出典: Zettai 連載の ADR-053（版と安定性）、ADR-054（道具と `check`）、ADR-055〜066
- [Effect](https://effect.website/): TypeScript 向けのライブラリ
- [fast-check](https://fast-check.dev/): プロパティベーステスト
- [typescript-eslint](https://typescript-eslint.io/)、[ESLint の no-restricted-syntax](https://eslint.org/docs/latest/rules/no-restricted-syntax)、[Oxlint](https://oxc.rs/docs/guide/usage/linter.html): 静的解析
- 関連ガイド: [テスト戦略ガイド](./テスト戦略ガイド.md)、[コーディングとテストガイド](./コーディングとテストガイド.md)、[ドメインモデル設計ガイド](./ドメインモデル設計ガイド.md)
