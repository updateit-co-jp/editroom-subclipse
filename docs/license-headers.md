# ソースファイルのライセンスヘッダー

このリポジトリの EPL 対象コードは Eclipse Public License v1.0 で公開します。第三者の著作権表示・SPDX・既存のライセンス条件は取り替えません。

| 対象 | ヘッダー |
| --- | --- |
| 上流から変更のないファイル、パッケージ名・import だけを変えたファイル | 上流のヘッダーを一字も変えず残す |
| フォークで新規作成したヘッダーのない EPL 対象ファイル | update it, Inc. の EPL ヘッダーを追記。すでに表示があればそのまま残す |
| フォーク後に実コードを編集した上流のファイル | 上流のヘッダーを残し、直後に `Modifications Copyright` のコメントを足す |

上流のヘッダーが元からないファイルは、編集した場合に `Modifications Copyright` のコメントだけを足します。上流の著作権表示を新たに作ることはしません。他者の著作権表示、既存の寄与者表示、SPDX はそのまま残します。複数のライセンスが記されているファイルや、EPL 1.0 と確認できない告知があるファイルに、自動で EPL の表示を加えません。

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

年は作成や変更に対応する値です。検査は既存の年や表示を変更しません。

## 対象のファイル

| 拡張子 | コメント形式 |
| --- | --- |
| `.java` | `/** ... */` |
| `.properties`、`.sh`、`.py` | `#`(`.sh` と `.py` では shebang の次の行から) |

`.mvn/`、`.travis-archive/`、`bundles/subclipse.doc/` と、XML・HTML・Markdown・画像などは対象外です。

## 検査と修正

```sh
releng/license-headers.py           # 検査。直す必要があれば終了コード 1
releng/license-headers.py --apply   # 必要な表示のみ追記
releng/license-headers.py --preserve-from <PR のベースコミット>  # フォーク内の既存表示も検査
```

- 上流の最後のコミット(`776381af`)と比べ、新規・編集・変更なしを判定します。パッケージ名の一括変更(`org.tigris.subversion.subclipse` → `jp.updateit.subclipse`)と、Java の package 行・import 行の差は、「編集」に数えません。
- フォーク地点や PR のベースから移動したファイルも追跡します。比較元が取得できない場合や既存表示が欠けている場合は失敗し、`--apply` でも既存の表示を削除・修復しません。内容を確認して元の表示を戻してください。
- 機密を示す文言が残っているファイルは、エラーとして報告します。
