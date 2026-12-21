# ソースファイルのライセンスヘッダー

このリポジトリは Eclipse Public License v1.0 です。先頭のコメントは、次の規則で付けます。

| 対象 | ヘッダー |
| --- | --- |
| 上流から変更のないファイル、パッケージ名・import だけを変えたファイル | 上流のヘッダーを一字も変えず残す |
| フォーク後に新規作成したファイル | update it, Inc. の EPL ヘッダーだけ |
| フォーク後に実コードを編集した上流のファイル | 上流のヘッダーを残し、直後に `Modifications Copyright` のコメントを足す |

上流のヘッダーが元からないファイルは、編集した場合に `Modifications Copyright` のコメントだけを足します。上流の著作権表示を新たに作ることはしません。他者(IBM、CollabNet など)の著作権表示を持つ新規ファイルは、その成果物の派生として、他者のヘッダーを残して `Modifications Copyright` を足します。

## 新規ファイル

```java
/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
```

## 編集した上流ファイル

```java
/** (上流のヘッダー。変更しない) */
/**
 * Modifications Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */
```

年は、そのファイルを作成・編集した年です。後の年に再び編集した場合は `2026-2027` のように範囲にします。会社の創業年(2006)ではありません。

## 対象のファイル

| 拡張子 | コメント形式 |
| --- | --- |
| `.java` | `/** ... */` |
| `.properties`、`.sh`、`.py` | `#`(`.sh` と `.py` では shebang の次の行から) |

`.mvn/`、`.travis-archive/`、`bundles/subclipse.doc/` と、XML・HTML・Markdown・画像などは対象外です。

## 検査と修正

```sh
releng/license-headers.py           # 検査。直す必要があれば終了コード 1
releng/license-headers.py --apply   # 修正
```

- 上流の最後のコミット(`776381af`)と比べ、新規・編集・変更なしを判定します。パッケージ名の一括変更(`org.tigris.subversion.subclipse` → `jp.updateit.subclipse`)と、Java の package 行・import 行の差は、「編集」に数えません。
- 上流由来かどうかは、フォーク地点の同じファイルにそのコメントがあったかで決めます。
- 機密を示す文言が残っているファイルは、エラーとして報告します。
