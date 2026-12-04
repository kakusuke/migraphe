# Migraphe Development Changelog

Claude session records. Newest entries first. This is the only place session records live — [CLAUDE.md](../CLAUDE.md) holds norms, not history.

### 2026-12-04 (Session 89)

**dependabot がライブラリを一度も更新していなかったので、バージョンカタログを dependabot が読める形式に移した（ユーザー判断）。**

- **原因**: カタログは `settings.gradle.kts` の `versionCatalogs { create("libs") { ... } }` にコードとして書かれていた。dependabot の Gradle 対応はこれを解析しないため、更新 PR は Gradle wrapper と GitHub Actions の分しか出ていなかった（ライブラリはこれまでの24件中0件）。JUnit 5.10.1、Jackson 2.18.2 などは導入当時のまま止まっていた。
- **変更**: `gradle/libs.versions.toml` に移し、`settings.gradle.kts` からは消した。Gradle はこのファイルを自動で `libs` として読むので、各モジュールの `libs.xxx` は変わらない。`slf4j-nop` と `net.ltgt.errorprone` プラグインはバージョンを行の中に直接書いていたので、新しいバージョン名を足さずに同じ形で書いた（`errorprone-plugin` を足すと `libs.versions.errorprone` の参照の仕方が変わるため）。
- **確認**: 全モジュールの `dependencies` と `buildEnvironment` の出力が、変更前後で一致した（2814行）。
- **リリースノート**: v0.8.0 のリリースノートに、0.7.x から上げる人向けの節（英語）を手で足した。PR #106 で、今後はタイトルに `!` が付いた PR が「Breaking Changes」欄に自動で載る。

### 2026-12-03 (Session 88)

**`validate` の CLI 表示で、エラーを欄に振り分ける根拠を本文の文字列から種類に替えた。PR #99（`enabled:`）のマージ後、ユーザーの依頼で別 PR として進めた。**

- **core**: `ConfigValidator.Problem` に `Kind`（PROJECT / ENVIRONMENT / TARGET / TASK / DEPENDENCY / CYCLE / OTHER）を持たせ、エラーを見つけた場所で付ける。割り当ては、それまで文字列で振り分けていた先と一致させた。
- **CLI**: `ValidateCommand` は `Kind` ごとに欄へ出す。`startsWith` / `contains` の判定、最初に一致した欄が取る仕組み、migraphe.yaml が無いときの `"not found"` 判定をなくした。これで、ユーザーが書いた値に `: Dependency '` を含むタスクのエラーも tasks 欄に出る（以前は dependencies 欄）。
- **記録**: ARCHITECTURE.md の CLI 表示の段落と、tidy-notes の罠の節を「種類で振り分け、文字列に戻さない」に書き換えた。
- **コードレビュー**（各指摘はユーザーに 1 つずつ確認）:
  - CLI が `problems()` の種類と同じ位置の `errors()` の文を対応させていた → `Problem.display()` が表示行を返し、`errors()` もそこから作る。CLI は `problems()` だけを読む（ユーザー判断）。
  - 全構成の検査で重複をまとめる鍵が「種類＋本文」 → 直さない。同じ本文なら同じ種類という前提をコメントに書いた（ユーザー判断）。
  - 設定の組み立てでメッセージのない例外が出ると `null` と表示される → 例外の型名で補う。設定ファイルからは再現できないため、文言を作る `describe` を切り出して単体テストした（ユーザー判断）。他の catch 節（`source + ": " + e.getMessage()`）は同種だが、届く入力が見つかっていないので触れていない。
  - 壊れた migraphe.yaml が「その他」に出るという指摘は、その手前の `resolveScanRoot` で例外になり到達しない（前回「直さない」と決めた件）。
- **2 回目のコードレビュー**（各指摘はユーザーに 1 つずつ確認）:
  - オーバーレイがプロジェクト値を型に合わない値で上書きすると、プロジェクト・targets (0)・tasks (0) が OK と出て原因が「その他」に出た → PROJECT にし、表示はプロジェクト欄で打ち切る。全構成の検査では、ほかの構成のエラーはプロジェクトのエラーを直した次の実行で出る。条件付きで打ち切る案は、まれな入力のための特例として退けた（ユーザー判断、ARCHITECTURE.md に記録）。
  - `problems()` が変更可能なリストのまま出ていた（単一構成・全構成の両方） → `ValidationOutput` のコンパクトコンストラクタで変更不可のコピーにする。
  - target の type・`enabled:`・タスク読み込みの catch も `describe` を使う。テストで失敗させられないため Red なしで変更した（ユーザー了承済み）。
  - `Problem` の引数変更は互換性を壊すという指摘は、`Problem` が未リリース（v0.7.1 に含まれない）なので対応不要。
  - 残る点: 打ち切ったときも末尾の「Validation failed with N errors」は隠れたエラーを含めて数える。
- **Version bump 0.7.1 → 0.8.0**（ユーザー判断）: `enabled:`、`!raw`、全オーバーレイの validate を出すため。タスクの値の `${...}` を展開するようになった変更（PR #97）、空の値を書いていないものとして扱う変更、`--env` なしの validate が全オーバーレイを検査する変更は既存の設定を壊しうるので、0.x の慣習どおり MINOR を上げた。

### 2026-12-02 (Session 87)

**PR #98 のマージ後に PR #99（`enabled:`）のコンフリクトを解消し、コードレビューの指摘を直した。方針の分かれる点はユーザーに 1 つずつ確認して決めた。**

- **マージ**: #98 の修正（Gradle の `variables`、ファイルのない task を id で示す、CLI の振り分け）と #99 の全構成チェック・`enabled:` を統合した。`--env` なしで全構成を検査するときの見出しの件数は、どれかの構成で検査した id の和集合（ユーザー判断）。
- **読み込みエラーは書かれた場所を示す**（ユーザー判断）。ファイルがあればファイル名、ファイルのない task・target は `task <id> (no task file; defined by task.* keys)` の形で id を示す。文言は既存のまま（ユーザー判断）。これまで外れていた `enabled:` の値エラー・自己参照と、target の読み込みエラー（id すら出ないことがあった）をこれに揃えた。`loadTargetDefinitions` は `loadTaskDefinitions` と同じく baseDir を受け取る。決定 37 の「必ずファイル名」と「target はまだファイル名を示さない」を書き直した。
- **validate**: 自己参照の `enabled:` を例外ではなくエラーとして報告する。値が不正な `enabled:` の task は宣言ありとして扱い、誤った依存エラーを重ねない。
- **CLI の振り分けで文字列を解析しない**: `ValidationOutput.problems()` が各エラーを本文と構成名に分けて返し、CLI はその本文で tasks・targets 欄に振り分ける。前置き `[...] ` を文字列から外す処理（`[` で始まり `] ` を含まないエラーで先頭 1 文字を削る。今は起きない）を削除した（ユーザー判断：作り変え。`errors()` は従来どおり）。
- **削除**: `MigrationGraph.validate()` と `ValidationResult`（ユーザー判断：デッドコード）。唯一の呼び出し元は、未解決の依存でも読み込めるようにした変更（f1bb149）で `hasCycle()` に置き換わっていた。tidy-notes の該当記述も直した。
- **2 回目のレビュー**: 無効な task も定義を組み立てて検査してから外す（ユーザー判断）。load も validate も同じ。これまで overlay で打ち間違えた id に `enabled: false` だけを書くと、ファイルのない task として読み飛ばされ、誤りに気付けなかった。その構成に定義のない target を指す無効な task はエラー（ユーザー判断）。代償として、無効な task も値をすべて展開できなければならない（dev にしかない target・変数を使う task は本番で `enabled:` だけでは無効にできず、base に定義を置く）。決定 38 を書き直した。既存テスト 3 件のフィクスチャを新しい方針に合わせた。指摘の 1 件（ファイルのない task の読み込みエラーがファイルを示さない）は誤検知で、すでに id を示して止まっていた。
- **説明文**: Gradle の `env` の javadoc と ValidateCommand のコメントを、env なしの validate が base とすべての overlay を検査する現状に合わせた。残りの既存不具合 2 件（不正な `project.scan-root` で validate が例外で落ちる／誤りのある task への依存が「見つからない」と報告される）は直さない（ユーザー判断）。
- **CLI の欄の振り分け**（ユーザー判断：直す）: 全欄を構成名なしの本文で振り分け、各エラーは最初に当てはまった 1 欄だけに出す。監査で、`tasks/` は再帰的に読むため `tasks/environments/`・`tasks/targets/` 配下の task のエラーが `contains` の判定で environment・targets 欄に取られると分かり、どちらも `startsWith` に絞った（tidy-notes に罠として記録）。
- **3 回目のレビュー**: 自己参照の `enabled:` を 1 回だけ報告する。値を展開できない無効な task も無効として記録し、依存元には「disabled」と出す。CLI の project・依存の欄もエラー文の形で振り分ける（循環の欄は確かめるテストがなく、元のまま）。`up` が止まるときの依存の一覧を task id の順に並べる。空の `enabled:` はエラーのまま（ユーザー判断、決定 37 の例外として決定 38 に記録）。決定 37 の「場所を示す」は定義の読み込みに絞った（ユーザー判断。plugin の `createTarget` の失敗にはファイル名が付かない）。壊れた `migraphe.yaml` で validate が例外で落ちる件は直さない（ユーザー判断。不正な `scan-root` と同じ箇所）。
- CHANGELOG: #99 の項目（旧 Session 87）を時系列どおり Session 84b として 84 と 85 の間に移した。
- Tests: TDD サイクルはすべて cycle-verifier で closed（件数の和集合は 1 回目の監査でテストの弱さを指摘され、overlay を 2 つにして直した）。

### 2026-12-02 (Session 86)

**PR #98 の 2 回目のコードレビューで挙がった指摘（重要 3 件、軽微 6 件）を直した。方針の分かれる 3 点はユーザーに 1 つずつ確認して決めた。**

- **task の並び順を id の辞書順にした**（ユーザー判断）。キーの集め方で順序が変わると、依存関係のない task 同士の実行順が変わる。
- **target の値を、ロードと同じくプラグインの target 定義にマッピングして検査する**。`username` の欠落や、`type` 以外のキーにある解決できない `${...}` を `validate` が見逃していた。これに伴い、必須項目の欠けていた既存テストのフィクスチャを補った。
- **構文の壊れたファイルは、そのファイルに対して 1 回だけ報告する**。overlay が同じ id のキーを設定していると、ファイルのない task・target としても重ねて報告していた。
- **空文字の `type`・`name`・`target` は未記入として報告する**。ロードと同じ扱い。「Unknown plugin type ''」「Target '' not found」ではなく「Missing required property」になる。
- **引用符つきでフィールドのない task キー（`task."db1/v1.0"`）を壊れたキーとして報告する**。引用符なしの場合と同じ扱い。これまでは id として拾い、name と target の欠落として報告していた。
- **CLI の `validate` で、ファイルのない task・target のエラーを tasks・targets 欄に出す。見出しの件数はファイル数でなく、検査した id の数**（`Checking tasks (4)...`。ユーザー判断）。構文エラーで読めなかったファイルの id も数える（ユーザー判断。そのファイルの id に対してエラーを出す扱いと揃える）。ガイドの出力例も直した。
- **取り消し：-D と変数では task を定義できないようにする変更（`yamlPropertyNames`）を入れたが、revert した。** ユーザーから「なぜ制約をつけるのか、シンプルなほうがいい」と指摘を受けた。決定 37 のとおり、どのソースの `task.*` キーでも task を定義する。打ち間違えた id は target のない task になって読み込みエラーになるので、黙って通ることはない。却下の理由を決定 37 に書いた。
- ドキュメント：
  - 決定 37 の見出しの日付（2026-11-25 → 2026-11-13）を直し、上の内容を書き加えた。
  - ガイド（英・日）の「ドットを含む id は引用符で囲む」は誤りだった。overlay ではそのまま書き、`-D` や Gradle 変数ではキーの中で `task."<id>".…` と引用符で囲む。
  - tidy-notes に「null 判定をヘルパーに出すと NullAway が追えない」を追記した。
- Tests: core・cli・gradle-plugin 100% passing。TDD 7 サイクル、すべて cycle-verifier で closed（1 サイクルは過剰実装の指摘を受けて削り、残った判断をユーザーに確認して次のサイクルで入れ直した）。

### 2026-12-02 (Session 85)

**PR #98 のコードレビューで挙がった 7 件をすべて直した。どれも「`validate` はロードと同じ解決で検査する」が成り立っていなかったケース。** あわせてマージ済みの PR #97 を取り込んだ（Session 84 の追記を参照）。

- **Gradle の `migrapheValidate` が拡張の `variables` を使っていなかった**。値を展開するようになったので、ロードでは解決できる `${var}` を「展開できない」と報告していた。`ConfigValidator.validate` が variables を受け取り、Gradle タスクが渡す。
- **target をファイルからしか見つけていなかった**。overlay だけで定義した target を指す task が「Target not found」になり、その target の `type` の誤りは見逃していた。ロードと同じ `ConfigLoader.extractTargetIds` を使う。
- **自己参照の `${a}` で `validate` が例外で止まっていた**。SmallRye は自己参照を `getConfigValue` からでも `IllegalArgumentException`（SRCFG00025）で投げる。task と target の `type` の読み取りで `RuntimeException` を拾う。tidy-notes に罠として記録した。
- **ファイルのない task・target のエラーが、存在しないファイル名を示していた**。ロードと同じく id で示す（`task <id> (no task file; defined by task.* keys)`）。ロード側のこの表示は、マージ時に足したまま未テストだったので、特性テストで固定した（変異を入れて落ちることを確認）。
- **壊れた `task.*` キーが 1 つあると、他の task の検査がすべて止まっていた**。そのキーだけ報告して飛ばす。ロードは従来どおり最初の 1 つで止まる。
- **overlay の project 値の型違い（`max-parallelism: abc`）で `validate` が例外で止まっていた**。報告して終える。
- **CLI の `validate` が、ファイルに結び付かないエラーを表示していなかった**（監査で発見）。エラーをキーワードで各欄に振り分けており、上の 3 種はどの欄にも入らず「すべて OK、でも N 件のエラーで失敗」と出ていた。どの欄にも入らなかったエラーを最後に「Checking other configuration...」としてまとめて出す。
- 英語版ユーザーガイドで `!raw` の段落から外れていた「`-D` の値は `\$` でエスケープ」の一文を元に戻した。
- Tests: core・cli・gradle-plugin 100% passing。TDD 9 サイクル（うち 1 つは宣言した特性テスト）、すべて cycle-verifier で closed。

### 2026-11-13 (Session 84b — PR #99, after Session 84 and before the PR #98 reviews)

**`enabled:`（決定 38）を実装した。dev/test でだけ seed を入れるという、このシリーズの元の目的。** #98 に積む PR。

- **disabled な task は D に入らない**。`enabled:` が false に解決された task はロード時に落とす。適用済みなら orphan になる。値は `true`/`false`（大文字小文字は問わない）だけを受け付ける。SmallRye の boolean 変換は未知の文字列を黙って false にするので使わない（打ち間違いで task が消え、適用済みのものが rollback 対象になるため）。
- **2 つのルール**。どちらも「未解決の依存」と同じ層に置いた（ロードは通り、`status` は動き、`validate` は報告し、`up` は何も適用する前に拒否する）。runtime: 有効な task が disabled な task に依存する（「not defined」ではなく「disabled」と報告する）。static: `enabled:` を宣言しない task が、宣言する task に値によらず依存する。グラフに `declareDisabled` / `declareConditional` で記録するので、`UpService(graph, history)` のシグネチャは変えていない。
- **`validate`**: 上の 2 ルールと、値の不正を報告する。disabled な task の項目は、それを無効にする構成では検査しない（ロードと同じ）。`--env` なしなら base と `environments/` のすべての overlay で検査し、同じエラーは 1 行にまとめて `[base, env: dev] …` と構成を前置きする。`--env` ありならその overlay だけ（ユーザーと決めた）。CLI の振り分けが前置き付きのエラーを落としていたのを直した。
- **確認**: #98 の内容を CLI と Gradle の両方で実際に動かして確認した（overlay での上書き、ファイルのない task の追加と `up`、`${dbtype}` の解決、overlay の target 補完）。Gradle デーモンが H2 のファイルロックを持ち続ける件は環境の問題で、本変更とは無関係。
- Tests: TDD サイクルはすべて cycle-verifier で closed。not-closed は 3 回あり、いずれも「テストのない分岐」の指摘だった。テストを足し、ミューテーションでその分岐が効いていることを確かめてから閉じた。

### 2026-11-13 (Session 84)

**決定 37 の残りを片付けた。`validate` を解決済みの設定の上に作り直し、task を `task.*` キーから見つけるようにした。** PR #97 に積む PR。

2026-12-02 に、マージ済みの PR #97（Session 82・83）を取り込んで衝突を解消した。番号が重なったので、この記録を 84 に振り直した。キーから見つけた task のうち、ファイルのないもの（overlay だけで定義したもの）は読み込みエラーに task ファイル名の代わりに id を出す。

- **overlay から task を上書きできていなかった**。`YamlConfigSource` は overlay の `task: {db1/x: …}` を `task.db1/x.*` に平坦化し、ドットを含むときだけ引用符で囲む。一方 task ファイルは常に `task."db1/x".*` で登録していた。SmallRye はキーを書かれたとおりに比べるので、overlay の上書きは一度も届いていなかった（実験で確認）。task のキーを SmallRye と同じ規則にした（`MultiFileYamlConfigSource.taskKeyPrefix`）。ドット入りの id もテストで固定した。
- **task を `task.*` キーから見つける**（決定 37 の方式 i）。ファイルのない id のキーは、その id の task を定義する。`task: {db1/seed: Seed}` のように id の後にキーがないものは、`StringIndexOutOfBounds` ではなく、キーを示す `ConfigurationException` にした。
- **`validate` をロードと同じ解決で検査する**。各ファイルを単体で構文検査してから、ロードと同じ設定スタック（`ConfigLoader.buildConfig` として切り出し）を組み、target の `type`、task の `name`・`target`・プラグインのマッピング・`dependencies` を解決後の値で検査する。`type: ${dbtype}`、overlay から来る `target:`、ファイルのない task への依存が正しく扱われる。
- **解決できない `${...}` は `validate` で例外にせず報告する**。`getConfigValue` は展開失敗を握りつぶして値を null にし、`getValue`（と `PrefixedConfigSource`）は SRCFG00011 を投げる。読む箇所ごとに扱いが違うので、tidy-notes に罠として記録した。task の閉じていない `${` は、ロードでも `validate` でもプロパティ名つきのエラーになる（`validate` で実測）。前の PR で「値が黙って消える」と書いていた記述は、task については事実と違ったので直した。
- Tests: core・cli 100% passing。TDD 9 サイクル、すべて cycle-verifier で closed。そのうち 2 サイクルは、テストのない分岐（ドット入り id の引用符、`continue`）を指摘されてテストを足し、ミューテーションで効いていることを確かめてから閉じた。

### 2026-11-25 (Session 83)

**Session 82 の修正を 2 回目のコードレビューにかけ、挙がった 10 件のうち 5 件に対応した（修正 3 件、取り下げ 1 件、整理 1 件）。**

- **CLI は `migraphe.yaml` に `!raw` があると全コマンドが落ちていた**。プラグイン解決のために `ConfigLoader` より先に走る `PluginConfigPreParser` が素の SnakeYAML で読んでおり、未知のタグとして拒否していた。Gradle プラグインは同じファイルを読めていた。事前パーサは何も展開しないので、`!raw` のスカラーをその文字列として読む。
- **`target:` が無い、または定義されていない target を指す task のエラーに、task ファイル名を付けた**。前者は `ConfigValidationException`、後者は素の `NoSuchElementException` で、どちらもファイルを示さなかった。ファイル名を付けるはずだった `type == null` の分岐は、`getValue` が先に例外を投げるので到達しないコードだった。`target` を読むためだけの使い捨てマッピング `TaskTargetOnly` と、そのための `SmallRyeConfig` 構築を削除した（値は `PrefixedConfigSource` が既に持っている）。
- **自分自身を参照する `${...}` のエラーにも task ファイル名を付けた**。SmallRye は循環を `IllegalArgumentException`（SRCFG00025）で知らせるので、Session 82 の `NoSuchElementException` の捕捉をすり抜けていた。
- **「`!raw` を含むリストは、カンマ結合されたキーが壊れる」という指摘は、実測して取り下げた**。インデックス、`getValues`、変換器（`String[]`）のどの読み方でも要素は書いたとおりに返る。結合キーを 1 つの `String` として読んだときだけ `\$` が見えるが、これは結合形式についての SmallRye 自身のエンコードで、要素内のバックスラッシュやカンマも同じように現れ（`a\\b`、`a\,b`）、タグなしで `\$` と書いた要素でも同じ結果になる。直さず、決定 37 に測定結果を書き、リストとしての読みをテストで固定した。
- **3 回目のレビューを受けて、task 1 件の読み込み全体を 1 か所で包む形に改めた**。上の 2 件はファイル名の付与を失敗箇所ごとに継ぎ足しており、`up:` が無い task やプラグイン未登録の type ではまだファイル名が出なかった。また target の `type` を `getConfigValue` で読むようにしたことで、`type: ${未定義}` が「Target type not found」と表示され、本当の原因が消えていた（Session 82 と同じ罠）。`loadTaskDefinition` が中身（`mapTaskDefinition`）の投げる例外をまとめて `ConfigurationException` に包み、`type` は必須の読み方に戻した。決定 37 の該当箇所は、成り立つ範囲に合わせて書き直し、不具合の経緯を理由として書いていた一節を削った。CLI の先読みは何も展開しないので、`plugins:` と `repositories:` に書いた `${...}` は展開されない。これも決定 37 に明記した（先読みが取り出す `project.scan-root` は、本番コードのどこからも読まれていない）。
- **持ち越し**: target の読み込み（`loadTargetDefinition`）は、展開できない値・自己参照のどちらでもまだファイル名が付かない。実行経路は target を task より先に読むので、target の `type` が展開できない・プラグインが無い場合は、CLI や Gradle では今もファイル名のない target 側のエラーで止まる（task ファイル名が付くのは `loadTaskDefinitions` を直接呼んだときだけ）。未定義の target を指す task のエラーは task ファイル名とキー名を含むが、「target が定義されていない」という意味は SmallRye の文言（SRCFG00014）から読み取る形になった。スカラー以外に付けた `!raw` は、事前パーサでは `ClassCastException` になる。`target: " "`（空白のみ）は「target が無い」ではなく type の検索失敗として報告される。task ファイルのエラーは CLI ではスタックトレース付きで表示される（`ConfigurationException` 全般の扱い）。`ConfigLoaderTest` の準備コードの重複。壊れた `migraphe.yaml` に対する事前パーサの例外にファイル名が無い点は Session 82 のまま。2 回目のレビューの残り 5 件（`validate` の食い違い、overlay でのリスト上書きが要素ごとの合成になる、読み込みの二乗、YAML の二重解析、task キーの引用規則を SmallRye から手で写している）は次の PR。
- Tests: 全モジュール 100% passing。TDD 4 サイクル、すべて cycle-verifier で closed。リストの読みを固定する 1 行は特性テストとして既存テストに追加（監査なし）。

### 2026-11-24 (Session 82)

**task の変数展開（決定 37、Session 81）をコードレビューにかけ、読み込みまわりの不具合 4 件を直した。** あわせて main を取り込み、CHANGELOG の衝突を解消した（Session 番号が重なったので 11-13 の記録を 81 に振り直した）。

- **空で書いた値で全コマンドが落ちていた**。`dependencies: []` や `description: ""` は空文字のキーになり、`PrefixedConfigSource` の `getValue(name, String.class)` が SRCFG00040 を投げていた。空の値は「書かれていない」として読む。target も同じ経路なので同時に直っている。
- **展開できない値のエラーに task ファイル名を付けた**。未定義の `${name}` や閉じていない `${` は、ファイル名のない `NoSuchElementException` で止まっていた。`ConfigurationException` に包んでファイルを示す。target 側はまだファイル名が付かない。
- **「閉じていない `${` は値がエラーなしで消える」という記述は、task・target の読み込みでは成り立っていなかった**（Session 81 の時点から読み込みエラー）。SmallRye は展開の失敗を、必須の読み方（`getValue`）では例外にし、任意の読み方（`getOptionalValue`・`getConfigValue`）では値なしとして返す。記述は後者での測定だった。ARCHITECTURE 決定 37、USER_GUIDE（日英）、tidy-notes を書き換えた。1 件目の修正を `getConfigValue` だけで書いたところ、実際に `down:` が黙って消える状態を一度作っており、2 件目のテストで見つけて塞いだ。罠として tidy-notes に記録。
- **YAML の構文エラーからファイル名が消えていた**。`!raw` のために SnakeYAML で先に読むようになり、その `YAMLException` が呼び出し側の `catch (IOException)` をすり抜けていた。実行時の読み込み 4 か所（`migraphe.yaml`・target・task・overlay）で捕まえる。共通関数の中で `IOException` に変える案は、`validate` の表示が「Invalid YAML」から「Failed to load」に変わるので退けた。
- **overlay の `task:` ブロックが task を上書きできていなかった**。task ファイルのキーは `task."db1/greet".name`、overlay の YAML が平坦化されるキーは `task.db1/greet.name` で、別物だった（YAML 側で引用符を付けても同じ）。task のキーを SmallRye の平坦化と同じ形（id にドットがあるときだけ引用符）に揃えた。決定 37 が保留していた「overlay の YAML が task キーに届くか」への答え。これまで `task.*` キーを読むものは無かったので、互換性の問題は無い。
- **決定 37 の冒頭が修正前の状態を現在形で書いていた**のを書き直した。`loadTaskDefinitions` と `PrefixedConfigSource` の Javadoc も同様。
- **持ち越し**（レビューと監査が挙げたもの）: CLI の `PluginConfigPreParser` が壊れた `migraphe.yaml` でファイル名のない SnakeYAML 例外を出す（`ConfigLoader` より先に走るので、今回の修正が CLI では効かない）。id にドットを含む target（`targets/db.v2.yaml`）は `extractTargetIds` が最初のドットで切る。スカラー以外に付けた `!raw` のエラーが分かりにくい。task 数に対して読み込みが二乗。`validate` の作り直しと task の発見元は Session 81 のとおり次の PR。
- Tests: 全モジュール 100% passing。TDD 4 サイクル、すべて cycle-verifier で closed。

### 2026-11-13 (Session 81)

**task ファイルの `${...}` を展開するようにし、展開させない値のための `!raw` タグを入れた（決定 37）。** あわせて、seed のような環境限定のタスクを書く `enabled:`（決定 38）を設計として決めた。`enabled:` の実装は次の PR。

- **task ファイルの `${...}` は一度も展開されていなかった**。`ConfigLoader.loadTaskDefinition` が task ファイル単体を interceptor なしで読んでいたため。USER_GUIDE は解決順に `tasks` を挙げていたので、仕様に対する不具合として扱った。経緯は Phase 10-1 で変数展開を target 向けに先送りし、Phase 12 で target だけが `mainConfig` 経由になって直った、というもの。task は target と同じく `mainConfig` の `task."<id>".` から結び付けるようにした。
- **D は「実行時の設定で解決した定義」と決めた**。実行・fingerprint・rollback payload・`enabled:` がすべて展開後の同じテキストを見る。fingerprint だけ展開前にする案、payload を展開前にする案は、H の 1 行の中で食い違うので退けた。値を変えると `[!]` になるのは、適用済みと今実行される内容が実際に違うからで、定義どおり。
- **SmallRye の展開は `${...}` 以外も変える**（3.9.1 で実測）。`$$`→`$`、`$` の前の `\` が消える、閉じていない `${` は値がエラーなしで消える、`${a::b}` は secret handler を探して失敗する。止めるフラグも値ごとの指定も無い。PostgreSQL の `DO $$` や関数本体、MySQL の `DELIMITER $$` がそのままでは壊れる。
- **`!raw` タグ**: YAML のスカラーに `!raw` を付けると書いたとおりの値になる。SnakeYAML（`smallrye-config-source-yaml` の compile 依存で既に同梱）でノードに組み立て、`!raw` の値の `$` を `\$` にエスケープして書き戻し、`YamlConfigSource` に渡す。展開は `mainConfig` で 1 回だけなので元の文字列に戻る（`$$`・`${x}`・閉じていない `${`・`\$`・`::` で実測）。`migraphe.yaml`・target・task・overlay のすべてと `validate` の読み込みに適用し、リストの要素にも効く。`.raw` サフィックス案（予約語と ordinal の問題）や、`${...}` だけを自前で展開する案（target と構文が分かれる）は退けた。
- **互換性を壊す変更**: `$$`・`\$`・`${` を本文に含む task は意味が変わる。`!raw` を付けて移行する。CLI テスト 3 件（PostgreSQL の DO ブロック・`$$` 関数、MySQL の `DELIMITER $$`）を `up: !raw |` に移した。閉じていない `${` で値が消えるのは SmallRye の仕様として受け入れた。
- **`validate` の読み込みも揃えた**が、値は展開も上書きもしないまま検査している（`target: ${t}` を「無い」と報告する）。task を `task.*` キーから見つける部分（決定 37 で選んだ方式）とあわせて、次の PR で `validate` を解決済みの設定の上に作り直す。
- **`validate` は読み込みの失敗を握りつぶす箇所がある**（`validateWithPlugin`、`extractTaskInfo`）。「受け付ける」テストだけでは検査が走ったか分からないので、読み込み箇所ごとにエラーを期待するテストで固定した。一度 Verify に over-implementation と指摘され、テストの無い置き換え 2 か所を戻してから入れ直している。tidy-notes に罠として記録。
- **ついでの修正**: `Environment`→`Target` の一括リネームで壊れた Javadoc 4 か所（`MapConfigSource` は「`target.` 接頭辞」と事実と逆のことを書いていた）。
- Tests: core・cli・gradle-plugin 100% passing。TDD 11 サイクル、すべて cycle-verifier で closed（途中で破棄した 1 サイクルは除く）。

### 2026-11-11 (Session 80)

**#94 `rebuild` で戻すものが無いとき、「All migrations are up to date.」と出た直後に適用が走っていた（CLI・Gradle）。** ロールバック対象が空でも DOWN の `DagExecutor` を回しており、その完了通知で listener が「何も実行していない」側の文言を出していた。対象が空ならロールバックの段ごと飛ばすようにした。`DagExecutor.execute` は空集合だと `onCompleted` を呼んで返すだけで履歴を読み書きしないので、飛ばしても失うものは無い（issue で確認が必要とされていた点）。

### 2026-10-16 (Session 79) — v0.7.1

**`rebuild` の不具合 3 件（#88〜#90）と、その途中で見つけた Gradle 側の 1 件を直した。** 期待する動きは「ブランチ切り替えと既存の書き換えは `rebuild`、新規追加は `up`」がそのまま通ること。

- **#90 ロールバック対象が無いと未適用を当てなかった（CLI・Gradle）**。`toRollBack` が空なら再適用の計画を見ずに `Nothing to rebuild.` で返していた。対象があれば未適用も含めて全体が当たるので、当たるかどうかがロールバック対象の有無で変わっていた。早期リターンは「落とすものも未適用も無い」ときだけにした。併せて確認表示と `--preview` に「Not yet applied — these are applied too:」として初めて当たるものを列挙する（再適用分はロールバック欄に既に出ている）。落とすものが 0 件のときは凡例を外す——空の一覧の説明になるため。
- **Gradle の `migrapheRebuild` は up 側の blocker をロールバックの後でしか見ていなかった**。再適用できない計画でも先に DOWN を流して DB を壊してから失敗し、`--preview` は 0 で終わっていた。ARCHITECTURE の「破壊的な相の前、`--preview` が戻る前」に反する。CLI と同じ位置で拒否するようにした。
- **#88 `rebuild` が `NO_COLOR` を無視していた**。`ConsoleExecutionListener(true)` 固定を、`up`/`down` と同じくコンストラクタで色の有無を受け取る形にした（既定は `AnsiColor.isColorEnabled()`）。
- **#89 定義の無いマイグレーションがロールバック欄で `[✓]` になっていた（CLI・Gradle）**。印を `toRebuild` に入っているかだけで選んでいたため。`[-]` を付けて凡例に加えた。欄から外す案もあったが、一覧の長さと要約行の件数を一致させておく方を選んだ。
- **作業環境の注意**: `migraphe-build` MCP サーバーは起動時のディレクトリ（`.mcp.json` の `--project-root .`）に固定されるので、worktree で作業すると元のチェックアウトを試験してしまう。今回は同じ `server.py` に `--project-root` で worktree を渡し、JSON-RPC を標準入力から流して使った。

### 2026-10-16 (Session 78)

**プロダクト名の表記を Migraphe に揃えた。** README とガイドのタイトル、ガイド本文の大半は `Migraphe` だったが、0.7.0 で書き足した節を中心に本文中のプロダクト名が小文字の `migraphe` になっていた（27 箇所: USER_GUIDE ja/en、ARCHITECTURE、PLUGIN_DEVELOPMENT ja/en、sample/README）。コマンド名・`migraphe.yaml`・リポジトリ名・Maven 座標・コードブロックとインラインコードの中は小文字のまま。CHANGELOG の過去エントリは記録なので触っていない。

調査中に `rebuild` の不具合を 3 件起票した: #88（`NO_COLOR` を無視）、#89（定義のない行に `[✓]` が付く）、#90（ロールバック対象が無いと未適用を適用しない）。

### 2026-10-08 (Session 77)

**ユーザーガイドが設計と食い違っていた 5 箇所を直した。** 実装と [ARCHITECTURE.md](ARCHITECTURE.md) が正で、ガイドが古い側。Java コードは無変更。

- **トラブルシュートが履歴テーブルの手打ち削除を案内していた（ja/en 両方）**。「再実行するには履歴から手動で削除します」→ `DELETE FROM migraphe_history WHERE node_id = ...` が、`down`/`amend`/`rebuild` の存在しない時代の記述のまま残っていた。設計は「手編集された行がどう読まれるか」まで決めている（Accepted limits）ので、公式ガイドが設計に反する操作を勧めている状態だった。`down` → `up`、定義を変えたなら `rebuild`、履歴を直接触るなという注意に差し替えた。
- **失敗したマイグレーションの再試行に FAILURE 行の削除を要求していた（ja/en 両方）**。適用済みの判定は UP + SUCCESS の最新行なので、FAILURE 行が残っていても修正したタスクは次の `up` で流れる。削除は不要で、かつ読めない行を自分で作る害がある。
- **`--env` の挙動が ja だけ古かった**。「存在しない場合は無視される」「`validate` と `generate` は読み取らない」の 2 点とも、決定 29 および `USER_GUIDE.md:689` では「存在しなければ失敗し、探したパスと実在するオーバーレイ名を出す」「全コマンドに届く」。
- **`[?]` の修復手段が ja/en 両方で `amend` だけになっていた**。[ARCHITECTURE.md:502](ARCHITECTURE.md) は「タスクファイルがまだ宣言している行は `upgrade-history` が列追加と同じ実行で埋める、宣言しなくなった行は `amend <id>` で撤回」。1 件ずつ `amend` させる案内になっていた。
- **`history.target` をデプロイ環境間で共有してはいけない旨が ja に無かった**。決定 29 は「`USER_GUIDE.md` に unsupported として明文化した」と記録しており `:715` には実在するが、ja に対応記述が無かった。
- **README の「アーキテクチャ」リンクが `CLAUDE.md` を指していた（ja/en 両方）**。設計判断は `docs/ARCHITECTURE.md` に移っており、CLAUDE.md は規範のみを持つ。

ガイド内アンカーの解決はスクリプトで全件確認した（切れリンクなし）。

### 2026-09-10 / 09-14 (Session 76) — v0.7.0

**D（定義）・H（履歴）・W（データベース）の三者が食い違ったとき、何を読み、何を名指し、何を運用者に委ねるか**を通した回。
9 本のスタック PR（#76–#84）に分けて main へ入れた。設計の一次資料は [ARCHITECTURE.md](ARCHITECTURE.md) の
「Drift and its repair」、プラグイン作者向けの移行点は [PLUGIN_DEVELOPMENT.md](PLUGIN_DEVELOPMENT.md) の
"What changed in 0.7.0"。

- **`Environment` → `Target` に改名した（#76、破壊的）**。1 つの語が 2 つの意味を背負っていた——`targets/` 配下の接続先と、`--env` で選ぶ設定オーバーレイ。前者を `Target`/`TargetId`（`TargetDefinition`/`TargetProvider` ごと）に寄せ、*environment* は `environments/*.yaml` だけを指す語に戻した。実行対象のノードは `selectedNodes`/`requestedNode` で、これも「target」とは呼ばない。**YAML の互換性は保っている**——`targets/*.yaml` → `target.<id>.*` のキー対応は以前のままで、利用者の設定は書き換え不要。
- **プラグインの入手経路を 3 つから 2 つに減らした（#77、破壊的）**。classpath と `plugins:` の Maven 座標だけになり、`plugins/` ディレクトリの JAR 走査を廃止。これに伴い `PluginRegistry` は `AutoCloseable` でなくなった——`URLClassLoader` を自前で作らなくなったので、所有するものが無く閉じるものも無い。Gradle デーモンのような長命プロセスでのリーク責任が構造的に消えている。
- **`DagExecutor` の完了勘定を「1 ノードにつき countDown ちょうど 1 回」に固定した（#78）**。多ければ適用中に走が終わり、少なければ固まる。所有権を `claimed` 集合への主張として実装し、上流失敗の伝播は**誰も主張していないノードだけ**を数える。机上の話ではなく、伝播が*推移的*なコーンを歩くのに `ReadyNodeTracker` は*直接*の先行だけで開始を判定するため、`execution.parallel: true` や `rebuild` の適用相で実際に踏める。割り込み時は**待ってから終わる**（仮想スレッドはデーモンなので join が要る）。
- **マイグレーションが自分を申告し、行がそれを記録するようにした（#79、破壊的）**。`MigrationNode.fingerprint(Fingerprinter)` と `Task.signature()` が default なしの必須メソッドになり、`ExecutionRecord` が 5 列増えた（`fingerprint` / `plugin_metadata` / `dependencies` / `origin` / `no_way_back`）。**責任の分割が要点**: プラグインは自分の内容の署名を出すだけで、綴じ方（正規化・推移閉包・区切り）は core が持つ。プラグインごとに畳み方が違えば、同じ編集が別トークンになったり別の編集が同じトークンになったりする。前像は `<長さ>:<本文>` で各部を囲み、core が読む 3 つ（name / noWayBack / targetId）を個数固定で先頭に置く——可変長の何よりも先に読めるため。未宣言の `noWayBack` は 1 バイトの `-`（長さは必ず数字で始まるので衝突しない）、空文字で宣言された理由は `0:` で別トークンになる。それは別の編集だから。
- **`status` がドリフトを boolean ではなく 5 状態で報告するようにした（#80）**。`UpContentState` = `UNCHANGED` `[✓]` / `NOT_APPLICABLE` `[✓]` / `CHANGED` `[!]` / `UNKNOWN` `[?]` / `UNREADABLE` `[E]`。「変わった / 変わってない」だけでは*比べられなかった*場合を表現できない。`UNKNOWN`（古い行に指紋が無い）と `UNREADABLE`（いまの定義が指紋を答えられない）を分けたのは手当てが違うから——前者は `upgrade-history` が埋められ、後者はプラグインを直すしかない。一緒にすると、直しようのない方に「アップグレードしろ」と言うことになる。`--check` は両ストアが一致しないかぎり非ゼロ終了。
- **`amend` を追加した（#81）**。名指した 1 件について「いま適用されているものが正しい」と履歴に記録する。`AmendBlocker` は 3 つ——定義にも履歴にも無い（`NoSuchMigration`）、UP タスクが `RollbackPayloadProvider` を実装しておらず何を記録すべきか申告できない（`CannotReportRollbackPayload`、クラス名を挙げる）、指紋が無い（`NoFingerprint`）。
- **ロールバックが定義の写しではなく履歴に従うようにした（#82、破壊的）**。従来は現在のタスクファイルから `down:` SQL を読み直し、*定義が名指す* target に対して実行していた。定義が動いた後では両方とも誤りで、`test` から `staging` に付け替えたタスクは、オブジェクトが `test` にあるのに `staging` に対してロールバックし、しかも履歴には成功が記録されていた。いまは記録された行が権威で、UP タスクが報告したペイロードを読み、行の `target_id` に接続する——宣言済みノードでも孤児でも同じ。復元できる target は `DownTaskRestorer` を実装して名乗り、名乗らない target に対しては**拒否する**（定義へフォールバックしない）。併せて `history.target` が設定済み target を指さない場合を失敗にした（メモリへの暗黙フォールバックは、本番 DB に適用しておきながら記録を捨てることを許してしまう）。未解決依存は**読み込める**ようにし、グラフを組めなくするのは循環だけにした——報告する手段まで失わせないため。
- **`rebuild` を追加した（#83）**。差集合だけを落として全部を当て直す。指紋が一致するノードには触らず、孤児は道連れに恒久的に落ちる（`down <id>` では id が無くて届かない）。`down` と同じ状態を同じ言葉で拒否する（同じ `DownPlanFormatter` が描画する）。適用相は `ExecutionContext.maxParallelism()` を読む——`rebuild` と `up` が同じプロジェクトで並列度を食い違わせないため。**引数は取らない**: 1 件だけ指定するのは `down <id>` + `up` で、受け取って無視するのは「やったつもり」と区別が付かない唯一の応答だから。
- **`init` と `upgrade-history` をコマンドにした（#84、破壊的）**。履歴テーブルは、最初にストアに触れたコマンドの副作用で出来ていた——`status` が報告するだけで作っていた。読むだけのコマンドが、読めるようになるためにデータベースへ書いてはいけない。全コマンドが先に存在を訊き、無ければ `init` を名指して拒否する。**`up` だけは例外**で今も作る（最初のマイグレーションを当てる瞬間が履歴の生まれる時点）が、**拒否文言は `up` を案内しない**——「報告できない」に「ではデータベースを変更せよ」と答えるのは手当てではない。`upgrade-history` は方言 DDL を「作る／変える」の 2 本に割り、`HistoryUpgrade`（`description`/`isPending`/`apply`）で宣言する。他コマンドは未適用がある間は拒否し、**件数ではなく内容を列挙する**——いつ流すかを決める運用者は、第 2 のデプロイがまだ読んでいる列を改名するのかを知る必要がある。穴埋めには core の指紋畳みが要るので `UpgradeContext`（`definitions()` + `fingerprinterFor(NodeId)`）が運ぶ。**`MigrationGraphView` には載せなかった**——全ビューが答える義務を負う一方、欲しいのはこの呼び出し元だけ。
- **`HistoryRepository.isInitialized()` に default を置かなかった**。存在するかを答えられないリポジトリは門番にかけられず、`true` を継承させると無い履歴を有ると名乗る。対して `upgrades()` は `List.of()` が正しい既定——新しいバックエンドには「前の形」が無いから。この非対称は「空が意味のある答えか」で分けている。
- **CLI の語彙を揃えた**。`--dry-run` は `--preview` を正名とし（Gradle は `--dry-run` を予約済みなのでタスク側は `--preview` のみ）、`down` の引数は `<version>` ではなく `<id>`、ヘルプは実在する全コマンドを列挙する。未知のコマンド語のときだけ全体ヘルプを出す（`migraphe down` の引数不足に全ヘルプを被せない）。
- **CLAUDE.md をコードから再構成できない内容だけに絞った**。パッケージ木・モジュール一覧・インターフェース一覧・CLI 構成・Tech Stack を削除——いずれも `ls` か manifest か `--help` 1 回で届く。実際に腐ってもいた: パッケージ木は #76 で改名された `Environment` 系を載せたままだった。28 項目に育った設計判断サマリも削除し、[ARCHITECTURE.md](ARCHITECTURE.md) への道標に置き換えた。同じ変更でルール 3 と 5 を書き換えている——旧文面が「一行要約をここに残せ」と指示し続けるので、次のセッションが書き戻してしまうため。240 行 → 84 行。

**移行の注意**: プラグインは**再ビルドが必要**で、再解決だけでは足りない。旧リリース向けにビルドされた jar は読み込まれたうえで最初の呼び出しで `AbstractMethodError` になる。履歴を共有している場合は、このリリースを入れた後に履歴ごとに 1 度 `migraphe upgrade-history` を実行すること。

### 2026-08-30 / 08-31 (Session 75)

- **fingerprint の中身を「UP SQL だけ」から「記録される定義そのもの」に広げた**（設計の詳細: [ARCHITECTURE.md](ARCHITECTURE.md) 決定 34）
  - トークンは **`up:` SQL + `down:` SQL + `autocommit` + 推移的依存**の SHA-256 になった。目的は「このノードは作り直しの対象か」を1回の比較で答えること。
  - **`down:` を含めるかは一度否決してから採用した。** 当初は「`down:` を外せば `[!]` が『DB が古い』を意味できる」と主張したが、これは修復コマンド群の根本方針——migraphe は **W（データベース）を読めない**ので、食い違いのどちらが正かを決めてはならない、それは常に運用者の判断（決定 33）——と矛盾する。「オブジェクトが古い」を意味しようとするトークンは、まさにその判断を下してしまう。加えて、分けても分けなくても **`[!]` が付くノードの集合は同一**で、差は「どのフィールドが違うか」を言えるかだけ。それは情報であって判断ではない。代償は隠さず明記した: `down:` だけの編集でもトークンは動き、ドリフトを再適用で解消する呼び出し元は作り直してしまう。`rebuild` が開発時コマンドであることがこれを許容可能にしている。
  - **閉包は core が計算し、正規化してプラグインに渡す。** `MigrationNode.fingerprint()` → **`fingerprint(List<NodeId>)`**（v0.6.0 に存在しないメソッドなので破壊的変更ではない）。ノードは**直接依存しか知らない**ので閉包を計算できない。3案のうち「直接依存だけ」は要件を満たさず（`a → b → c` で `a → b` が切れたら `c` も動くべき）、「グラフをプラグインに渡す」は正規化が全プラグインに散り、1つズレた瞬間に全行が `[!]` になる。よって core が計算・正規化し、プラグインは渡されたものを畳み込む。
  - **閉包は宣言を辿る。隣接リストではない。** `unresolvedDependencies()` が既に明言している原則——*ノード自身こそが「何を宣言したか」の拠りどころ*——に従う。`fromNodesUp`（本番グラフの構築元）は一覧に無い依存 id を隣接リストから落とすため、そこから読むと **`tasks/a.yaml` を消しただけで依存元の閉包が縮み、誰も編集していないノードが `[!]` になる**。fingerprint がまさに対象とする孤立マイグレーションの場面で誤報が出る。順序は `NodeId.value()` 昇順（`getAllDependencies` は `HashSet` を返すので、そのまま畳むと実行ごとにトークンが変わる）。
  - **解消できない残余を1件、テストで固定して受け入れた。** 削除されたノード自身が依存を持っていた場合、その先のうち**他の宣言経路から届かないもの**が閉包から落ちる（ダイヤモンド型は無傷、鎖状は落ちる）。グラフからは復元できない。履歴に `dependencies` 列があれば復元できる（グラフに無いノードの宣言をその行から読める）が、fingerprint が定義だけの関数でなくなる。`rebuild` がその列を必要とするので、判断はそこまで先送り。
  - **プリイメージの枠組み。** 各 SQL と各依存 id は `<長さ>:<本文>`、autocommit は `t`/`f` 1文字、**down 無しは `-`**（数字でないので長さ前置と衝突しない）。素朴な連結だと依存1つの `ab` と2つの `a`,`b` が同じ文字列になり、区切り文字方式は id に区切り文字が現れた瞬間に破綻する。**down 無しと down が空文字は別トークン**——「ロールバックを消した」と「ロールバックを空にした」は別の編集。
  - **導出方式のプレフィックスは入れなかった**（明示的に否決）。「古い方式で計算された」と「内容が変わった」を区別するために提案したが、契約はプラグインに規約を**お願い**できるだけで、守る気のあるプラグインは導出を勝手に変えない——防ぎたい相手の善意に依存していて穴を塞げていない。被害は有界で既に対処法がある: プラグインが導出を変えると全行が `[!]` になり、`amend` が解消する。
  - **配線そのものを測るテストを3本足した。** core の呼び出し3箇所（`DagExecutor` / `StatusService` / `AmendService`）はいずれも `graph.canonicalTransitiveDependencies(node.id())` を渡すが、既存のテストダブルは**全部が引数を無視して固定トークンを返す**ため、`List.of()` に差し替えても1件も落ちなかった。渡されたリストを返すダブル（`DependencyEchoingNode`）を追加し、3箇所それぞれに mutation で識別力を確認したテストを置いた。フィクスチャは必ず**2ホップ先**にノードを置く——さもないと「直接依存を渡す」誤りを見逃す。
  - **期待値は全て実装の出力から写さず、仕様から別スクリプトで先に計算した。** 実 PostgreSQL の `fingerprint` 列を生 SELECT する end-to-end テストの2件も同様で、`002_add_index` の期待値は `001_create_users` への依存を含むため、**core が空リストを渡していれば不一致になる**。
  - **javadoc は4回目の書き直しになった。** このクラスの javadoc は「テストが固定していないことを絶対的な根拠として書く」失敗を繰り返しており（`.claude/skills/tdd-cycle/references/migration_node_fingerprint.md` がそのために存在する）、今回も監査に2件突かれた: 「このノードが記録する**すべて**」は偽（`no_way_back` や `name` は動かさない）、「**定義が記録と一致しているか**を答える」も偽（`target:` を変えてもトークンは動かない）。autocommit については**データベースへの影響を一切主張せず**、トレードオフとその代償だけを書いた。
  - **`downSql.strip()` を何も固定していなかった**（監査の指摘）。このメソッドで未固定の変異がすり抜けた前科が2回あり、これが3回目。前後に空白を持つ down SQL が無装飾版と同じトークンになることを固定し、mutation で確認した。
  - ユーザー向けドキュメントの `[!]` の説明が**破壊的な助言になっていた**。「`up` の内容が編集された。ロールバックして再適用せよ」と書いてあったが、`down:` だけの編集では DB オブジェクトは1つも変わらず、しかも再適用で走るロールバックはどのみち編集後のものなので、その助言は無意味かつ破壊的。両言語で修正した。

### 2026-08-27 / 08-28 (Session 74)

- **`--preview` を CLI にも実装し、`--dry-run` と同義にした**
  - ドキュメントと Gradle プラグインは既に `--preview` を使っていたが、**CLI には存在しなかった**。`migraphe up --preview` は `Error: Target not found: --preview` になっていた（フラグでない引数はターゲット名として解釈されるため）。`Main.parseDryRun` が両方を受け、`boolFlags` に `--preview` を追加。ドキュメント上は `--preview` を推す（Gradle の `--dry-run` が Gradle 自身に予約されている問題を回避しつつ、両者の綴りを一致させられる）。
  - 併せて `Unknown command` の二重出力を修正。`createCommand` が「未知のコマンド」と「引数が不正」の両方で `null` を返していたため、`down` の引数エラーの後にも `Unknown command: down` が出ていた。println を `default` アーム内に移動。

- **UP 内容の fingerprint を記録し、適用後の定義編集を検知できる土台を作った**（設計の詳細: [ARCHITECTURE.md](ARCHITECTURE.md) 決定 30）
  - **発端**: 紹介記事の下書きで「down は現在の定義を実行するので、ブランチを切り替えても down して up し直せば開発に戻れる」と書いたところ、利用者から「そういえば試してない」と指摘され、実際に H2 プロジェクトとビルド済み CLI で検証した。**結果は逆で、タスクファイルを消すとノードは `status` からも `down --all` からも消え、DB のオブジェクトだけが取り残される**。記事の該当箇所を実測に合わせて修正し、孤立マイグレーションを down できるようにする作業の第一歩として fingerprint に着手した。
  - `MigrationNode.fingerprint()` は `default null` を返すインターフェースメソッド。javadoc は**レビューで4回差し戻された** — いずれも「実装できない絶対値」を書いていたため。特に「入力が変われば必ずトークンも変わる」は `strip()` 後のハッシュでは偽（末尾改行の追加でトークンは変わらない）で、緑のテストが反例になっていた。最終形はトークンが**不透明**であること、`null` は「不明」で決して「変更なし」ではないこと、導出はプラグインの裁量、呼び出し側は**報告するだけで自動修復してはならない**ことだけを言う。
  - `JdbcMigrationNode` は `upSql.strip()` の **SHA-256 16進**。ノードID・名前・autocommit は含めない。SQL をパースして「意味的に有意な差」を判定する道は採らず、代わりに未使用だった `upSqlFromFile` / `upSqlFromResource` / `downSqlFromFile` / `downSqlFromResource` を `@Deprecated(forRemoval, since="0.7.0")` にした（外部ファイルの改行がトークンの一部かを決めずに済む）。SnakeYAML 2.4 が CRLF を LF に正規化することを実測（CR 0 / LF 3）した上で、コード側の改行正規化は削除。
  - 列は3方言すべてで **`TEXT`（幅を切らない）**。契約がトークン長を宣言しないため、非 strict な MySQL で黙って切り詰められると「変更なし」のノードが永久に「変更あり」と報告される。検出ガード付きステップで追加（`ALTER TABLE ADD COLUMN` に可搬な `IF NOT EXISTS` が無いため）。
  - `ExecutionRecord` に11番目の成分を追加。**canonical constructor は 10→11 引数の破壊的変更**（呼び出し10箇所、利用者承認済み）。`upSuccess` は呼び出しが約50箇所あるため6引数オーバーロードを追加し、5引数版は `null` で委譲。
  - `StatusCommand` を `StatusService` 経由に統合した — それまで **`StatusService` には production の呼び出し元が1つも無く**、CLI とサービスが同じ計算の別実装になっていた。読み取り側がこの比較をどう報告するかは下記の別項目。
  - 鎖を端から端まで通すテストを追加（`UpCommandTest`、実 PostgreSQL で `migraphe_history.fingerprint` を生 `SELECT`）。各リンクの単体テストは既にあったが、`DagExecutor` を実 `JdbcMigrationNode` と実 `JdbcHistoryRepository` の間で回すものが1つも無かった。**リポジトリ自身のライタを通さずに列を読む唯一のテスト**でもあり、新品コンテナでは create-then-alter のスキーマステップも踏む。

- **`DagExecutor` の完了会計を例外に耐えるようにした — 同じ形の欠陥3件を修正、1件は既知として残す**（設計の詳細: [ARCHITECTURE.md](ARCHITECTURE.md) 決定 31）
  - 4件すべて同じ機構。coordinator はノード数の `CountDownLatch` がゼロになるまで回り、dispatch されたノードは仮想スレッドの `finally` で自分を数え、`propagateFailure` はスキップしたノードを数える。**「1ノードちょうど1回」から外れると、実行はハングするか早すぎる集計で終わる。**
  - **(a) `fingerprint()` が投げるとハングした**。`recordSuccess` から無防備に呼んでいたため `processCompletion` が飛ばされ、後続が ready キューに入らないまま latch がゼロにならない。`migraphe up` が戻ってこない。契約上の「不明」である `null` に落とすようにした（DDL は既にコミット済みで、記録を失う方が悪い — 次回また適用される）。**この握り潰しは無音**（`ExecutionListener` に警告用のフックが無く、追加は別の設計変更）。
  - **(b) `history.record()` も同じく無防備だった**。`JdbcHistoryRepository.record` は `SQLException` を `JdbcException` に包むので、ノードの DDL がコミットした直後に履歴 DB の接続が切れると同じハング。**(a) より遥かに到達しやすい**（(a) は JVM に SHA-256 が無い場合しか起きない）。`task.execute()` 以降の本体全体を try/catch で包み、catch は**リポジトリを一切呼ばずに**失敗を報告してスキップを伝播する（失敗記録を書けば同じ例外で再び落ちる）。適用は成功したが記録を失ったノードは*失敗*として扱い枝を止める — 後続を走らせると、記録の無い祖先の上に記録済みの子孫が載る。
  - **(c) スキップと通知されたノードのマイグレーションが実際に走っていた**。coordinator の `failedNodes` チェックが `semaphore.acquire()` の**前**にあったため、チェックを通過して許可待ちしている間に他ノードの `propagateFailure` がそれをスキップ済みにし、許可が返った瞬間に dispatch されていた。**並列設定は不要** — `maxParallelism=1`（既定）では許可待ちがそのまま窓になる。必要なのは「対象集合への経路が適用済みノードを通る」形だけ（`ReadyNodeTracker` は in-degree を `targetNodes` 内で数えるが `propagateFailure` の cone はグラフ全体を辿るので、`a→b→c` で b が適用済みなら `targetNodes={a,c}` で c は最初から ready）。許可取得後に再チェックする。
  - **(d) 未修正の既知の不具合**: **実行中**のノードがスキップされると latch が二重に減る。`propagateFailure` が数え、そのノード自身の `finally` でも数えるため、`maxParallelism >= 2`（`execution.parallel: true`。既定の `maxParallelism` は `0` = 無制限）では他ノードが DDL 途中なのに latch がゼロに達し、`execute()` が集計して戻る。仮想スレッドは daemon なので **CLI がその文の実行中に終了しうる**。同じ実行で、コンソールが skipped と表示したノードに*成功*の履歴行が書かれ、次回の `up` はそれを適用済みとして扱う。`failedNodes` の再チェックでは塞げない（チェックと `executeNode` の間の窓は原理的に消せない）ため、coordinator と `propagateFailure` のどちらか一方だけがノードの通知と countDown を所有する原子的な claim が必要。**別 PR。**
  - 残る follow-up: catch 内の `listener.onNodeFailed` / `propagateFailure` の `onNodeSkipped` が投げた場合の同型のハング（in-tree の listener は投げない。トリガはプラグイン供給の listener）／失敗パスで `history.record(failure)` が投げると `onNodeFailed` が2回走り表示の件数が合わない（実行制御は無事）／`"applied, but recording the result failed: "` はオペレータ向けの唯一の手掛かりだがどのテストも固定しておらず、DOWN 実行でも `result.isOk()` だけを見るので「適用した」と嘘をつく／`StatusService` が `node.fingerprint()` を無防備に呼ぶ（現状 production の呼び出し元が無いので到達不能、ドリフト表示を配線する時に扱う）。

- **汎用履歴リソースは PostgreSQL で動く — 「動かない」という前提が誤りだった**
  - PostgreSQL リソースのコメントは「PostgreSQL は `information_schema` の `sql_identifier` ドメインと比較される裸のプレースホルダの型を推論できないので、明示的にキャストしている」と書いていた。これを根拠に `type="jdbc"` + PostgreSQL ドライバは壊れていると考えていたが、**誰も検証していなかった**。
  - 実測すると普通に初期化できる。履歴テーブルを落としてから汎用リソースだけを走らせたところ、汎用の `CREATE TABLE` が宣言していない `fingerprint` 列が実行後に存在した — 検出クエリが走って「列が無い」と報告し `ALTER` が適用された場合にしかありえない。TDD サイクルとしては赤が出ないので成立していないが、汎用リソースを実 PostgreSQL に当てるテストはこれまで1本も無かったため、カバレッジの追加として残した。
  - コメントを事実に合わせて修正。`CAST` は残した（動作に必要ではないが、比較の型をその場で明示するので害もない）。

- **`status` がドリフトを報告するようになった — boolean ではなく5値で**（設計の詳細: [ARCHITECTURE.md](ARCHITECTURE.md) 決定 32）
  - **利用者の指摘で設計が変わった**: 「プラグインの契約としては fingerprint は nullable なんだよね? ということは、プラグイン側が null 返したときに期待するのは、チェックはしないから fingerprint で判断しないようにしてほしいってことなんじゃないかな? だとすると、? が出てるってのはちょっと意味がかわってくるよね。? が出てるのは状態がよくわかんないときだと思うんだ」。**null は2種類ある** — ノード側の null はプラグインの opt-out（「これで判断するな」）、履歴行側の null は「記録が無いので判らない」。`upContentChanged()` は両方を `false` に畳んでおり、boolean としては正しいが表示に必要な情報を落としていた。
  - `UpContentState` は `NOT_APPLICABLE`（未適用、または opt-out。両者は `executed()` で区別）/ `UNKNOWN` / `UNCHANGED` / `CHANGED` / `UNREADABLE` の5値。**`UNREADABLE` を独立させた**のは、インターフェースの default 実装が `null` を返して投げないため「投げた = override している = 故障」であり、かつオペレータの取るべき行動が違う（プラグインを直す / baseline を打つ）から。
  - **判定順序が load-bearing**: `latestRecord == null` を先に返すので、壊れたプラグインの*未適用*ノードには fingerprint を求めない。この不変条件を押さえているテスト行は1つだけなので、tidy-notes に「冗長として消すな」と記録した。
  - マーカーは `[ ]` 未適用 / `[✓]` 変化なしまたは対象外 / `[!]` 変更あり / `[?]` 不明 / `[E]` 読めない。`[E]` を ASCII にしたのは `✓` が端末によって全角になり整列の前例を作っている一方、`×` は「このマイグレーションが失敗した」と読めてしまうため。5つとも末尾スペース込みで4文字。`switch` に `default` は置かない（列挙に値を足したらレンダラが見た目を決めるまでコンパイルが通らない方が安全）。
  - **描画は core で共有**。まず Gradle タスクを `StatusService` 経由に統合し（レンダリングのラムダの中からリポジトリを引き、`int[]` でカウントする重複実装だった）、その結果 CLI と1文字違わなくなったことを根拠に `StatusLineFormatter` を抽出した。この抽出で **Gradle 側の実行済みブランチ（`[✓]` と `(duration, timestamp)`）に初めて単体テストの傘がかかった** — noop プロバイダが呼び出しごとに新しい `InMemoryHistoryRepository` を返すので、TestKit では `migrapheUp` と `migrapheStatus` が履歴を共有できず、そこは原理的にカバーできない。
  - 配線の前に読み取り側の `node.fingerprint()` をガードした（マーカーを繋いだ瞬間、投げるプラグインで `status` が落ちる経路になるため）。書き込み側（`DagExecutor.fingerprintOf`）が `null` に落とすのに対し読み取り側は `UNREADABLE` を報告する、という**意図的な非対称**。
  - boolean の `upContentChanged()` は列挙ができた時点で削除（未リリース。`validate`/`reconcile` は `CHANGED` と `UNKNOWN` を区別して警告したいはずなので、boolean は今後の作業にも形が合わない）。
  - **アップグレードの帰結**: 列が無かった時代に適用された行はすべて `UNKNOWN` = `[?]` になり、しかもこれは一過性ではない。`up` は適用済みノードを除外するので fingerprint を埋めず、`down` は対象と**その推移的な依存元すべて**を巻き戻すので、鎖の先頭を1つ更新するには下流全部を実 DB に対して破棄して作り直すことになる。**baseline 相当の操作が無い限り `[?]` は恒久的に残る** — これが `baseline`（実行せずに現在の定義を適用済みとして記録。「DB が正しい、履歴を合わせる」）と `reconcile`（ずれているものを down して再 up。「定義が正しい、DB を合わせる」）を別物として計画している理由。

- **新コマンド `amend` — ドリフトを「履歴側を直す」方向で解消する**（設計の詳細: [ARCHITECTURE.md](ARCHITECTURE.md) 決定 33）
  - 決定 30/32 でドリフトが**見える**ようになったが**直す手段が無い**状態だった。特に `[?]` は一過性ではなく、`up` は適用済みノードを除外するので fingerprint を埋めず、`down` は推移的な依存元すべてを巻き戻すため、1つ解消するために下流を実 DB に対して作り直すことになる。よって修復コマンドは fingerprint と**同じリリースに入れる必要**があった。
  - **状態ではなく「どちら側を正とするか」で分解した**。利用シーンを列挙すると、同じ `[!]` が「ファイルを直した」場合と「DB を手で直した」場合で正反対の答えを求めることが分かったため。結果: `amend`（履歴 ← 定義、DB は触らない）/ `rebuild`（DB ← 定義。down して再適用し、DB にしか無いものを落とす。`dependencies` 列が前提、次回）/ `baseline <id>`（既存 DB の取り込み。未記録ノードを INSERT、別途）。**0.7.0 は `amend` のみ**。
  - **命名**: 最初の候補 `reconcile` は「どちら側に寄せるか」を含まないため `--accept` / `--reapply` のような必須フラグを要し、意味がフラグ側にあるコマンドは間違ったフラグで叩かれる。利用者の「歴史修正だよーという単語選びはできる?」を受けて `amend` に決定。動詞が対象を明示する。
  - **対象はドリフト集合（`UNKNOWN` ∪ `CHANGED`）で、ノード指定も `--all` も無い**。挙げた利用シーンがどれも全体を要求したため、セレクタは「作業を中途で放置する手段」にしかならない。`AmendService.isDrifted` の `switch` に `default` を置かないのは `markerFor` と同じ理由。
  - **書き込みは既存行の `UPDATE`**。行を append する案は構造的に不可能で、`wasExecuted` は全実装で「最新行が UP かつ SUCCESS」なので、完全な偽の適用行でない限りノードが「未適用」に読まれて次の `up` が実 DB に DDL を流し直す。そして完全な偽の適用行にすると `status` が `(0ms, 今日)` を表示し、**画面が適用時刻について嘘をつく** — `UPDATE` なら `executed_at`・実行時間・保存済みロールバック SQL がそのまま残る。
  - **`HistoryRepository` 本体は変更せず、capability interface `HistoryFingerprintUpdater` を新設**。`default` メソッド追加案は `SynchronizedHistoryRepository` が全メソッドを明示 override しているため**追加分だけ throwing default を静かに継承**する。既存の `SqlContentProvider` と同じ `instanceof` 検出の前例に従い、「実装していない」を型で表せる形にした。`JdbcHistoryRepository` の1実装で3方言に効き、`InMemoryHistoryRepository` は別途実装（`history.target` が未設定のとき、および `noop` で返るのがこれ）。**`fingerprint` 列は3方言すべてに既存のため DDL 変更はゼロ**。
  - **UP+SUCCESS のガードは `AmendService` 側に置いた**。capability の契約は「この行を書き換える」であって、リポジトリは理由を知り得ない。これは理論上の話ではなく、`wasExecuted` と `findLatestRecord` が食い違うテスト用リポジトリ（サードパーティ実装が実際に取り得る形）で `plan()` が**ロールバック行の id** を指すエントリを生成し、そのまま書き込んで成功と報告する経路が実在した。
  - `plan()` と `apply()` を分離し、`--preview` と確認プロンプトが**実際に書き込む集合そのもの**を表示する。書けた数が計画数より少なければ行が消えたということで、CLI は終了コード 1、Gradle は `GradleException`（ビルドには持ち帰る終了コードが無い）。
  - **`previous_fingerprint` 列は入れない**（利用者が明示的に却下 — 「開発DBにそこまでする義理はない」）。帰結として `amend` 後は「差があった事実」が復元できないので、capability の javadoc・`CHANGED` 行の警告表示・ユーザーガイドの3箇所に明記した。
  - CLI（`amend [-y] [--preview]`、`--env` も従来どおり効く）と Gradle（`migrapheAmend`、`--preview` / `-Pmigraphe.amend.dryRun`）の両方に配線。Gradle 側に確認プロンプトは無く、これは他5タスクと同じ方針（Gradle タスクは stdin を読まないし、`migrapheDown --all` は既に無確認で DB オブジェクトを壊す）。

- **リリースノート**: 破壊的変更を含む（minor bump）。`ExecutionRecord` の canonical constructor が 10→11 引数になるため、**それを直接呼ぶプラグインは再コンパイルが必要**。`MigrationNode.fingerprint()` は `default` メソッドなので既存プラグインは無変更で動く。`upSuccess` の5引数版も残る。利用者向けには (b)(c) の修正が効く — どちらも既定構成（逐次実行）で踏めるもので、(b) は履歴 DB の障害でコマンドが戻らなくなる問題、(c) はスキップと表示されたマイグレーションが実際に走る問題。`status` は fingerprint のずれを `[!]`、記録の無い行を `[?]` として表示する — **アップグレード直後は既存の適用済みノードが全部 `[?]` になる。これを解消できるのは新コマンド `migraphe amend` だけ**（`up` は適用済みノードを飛ばすので後から埋めない）。**(d) は未修正のまま残る** — `execution.parallel: true` を使っている場合は上記を参照。

### 2026-08-21 (Session 73)

- **`/tdd-cycle` を「5 subagent 直列」から「Plan/Red/Green/Tidy はメインコンテキスト + `cycle-verifier`(Opus) が事後監査」に再設計**
  - **動機は実測**: Session 65 のビルドログ(`/tmp/migraphe-build-mcp/*.log`)を計測したところ、1 サイクル 8 分のうち **Gradle 実行は合計 60 秒**(各 3〜13s)で、残り約 7 分は **5 体の subagent がゼロから同じ 2 ファイル(本番 + テストクラス)を探し直す時間**だった。前回計測でも 1 サイクル ~218k tokens。ボトルネックはビルドではなく委譲そのもの。
  - **決め手**: 実際に観測された失敗(Session 54 の 340 行クラス生成、no-op サイクル)は**順序違反ではなくスコープと計画の質**の問題で、前回 eval でもフェーズ規律は PASS だった。順序を守らせるためだけに分割コストを払う理由が無い。
  - **旧構成の構造的欠陥 4 点**: (1) `regression-guard` は「diff だけ見ろ」と指示されながら `Bash` を持たず親も diff を渡さないため実質機能していなかった、(2) 全 agent 冒頭の「jdtls-lsp を優先せよ」は subagent の `tools:` に無いツールへの参照、(3) agent プロンプトの事実が陳腐化(Gradle 8.5 / 304 tests / モジュール 5 個 ← 実際は 8 個)し `run_test` の module 指定ミスを誘発、(4) SKILL.md に YAML frontmatter が無く `name`/`description` 未定義。
  - **Red ゲートが規律の要**: 同一コンテキストでは「構造上できない」を作れないため、代わりに*観測可能な証拠*を要求する — 本番を 1 行でも編集する前に `run_test` の**非ゼロ exit_code を実際に観測**していること。親は実行記録(順序・exit code・失敗理由・`log_path`)を積み、verifier に diff と共に渡す。
  - **ゲート違反は修正不能として扱う**: 当初「Fix, re-verify」と書いていたが、独立レビューで「revert → 赤を再実行 → 再適用が唯一従える手順になり、答えを知った後に再現した赤を正直なサイクルと区別できない」と指摘され、**報告してそのままクローズ**に変更。「ゲートは書類ではなく規律を測る」ため。
  - **characterization は Plan での事前宣言のみ有効**に変更(事後宣言は緑を見た後の逃げ道になるため `test-validity` 扱い)。characterization では Green を飛ばすので **Tidy 差分が本番差分の全体**になる点を verifier のチェック対象に追加。
  - **`cycle-verifier` の 5 チェック**(うち 3 つは旧構成で未検査): `gate` / `test-validity`(振る舞いでなく実装をなぞっていないか) / `over-implementation` / `scope` / `regression`(severity タグ付き)。差し戻しは `test-validity` と `over-implementation` のみ(修正が実在するため)、**再監査は 1 回まで**、二度目も食い違えばユーザーが裁定。
  - **ゲート順序はログから独立に立証できる**(実運用で発見): Gradle ログの `:<module>:compileJava` が `UP-TO-DATE` か実行済みかで、その実行時点で本番ソースが変更済みだったかが分かる。記録の記述に依存しない唯一の証拠なので verifier の必須手順にした(限界も明記 — `compileTestJava` は別タスク、revert-then-replay までは弾けない)。
  - **tidy notes を蒸留**: `.claude/agent-memory/tidy-after-green/` を `.claude/skills/tdd-cycle/references/` へ移設したうえで **1,093 行 → 188 行**に圧縮。基準は「将来の Tidy の挙動を変えるか」で、セッション番号・日付・作業履歴は全削除。per-class ノートに埋もれていた一般則(`replaceAll` の再コンパイル、`%02x` の widened int バグ、`Locale.ROOT`、Map の事前登録ループ削除条件、サブクラスコンストラクタの `this()` 委譲 等)を索引 `tidy-notes.md` に引き上げ、索引末尾に**「diff が該当パスに触れたときのみ開く」ゲート表**を置いた。`graphcanvas.md` は削除 — 記述対象の `GraphCanvas`/`Row`/`GroupInfo` が既に存在せず(`GridCanvas` に改名済み)、唯一生きていた記述は索引と重複していた。
  - **検証**: 独立 subagent 2 体で (a) 設計の敵対的レビュー(10 件指摘、すべて反映)、(b) 全記述の現行ソース照合(61 件中 9 件の誤りを検出・修正。`SchemaTableKey` は実在しない型、「テストが行順序を厳密に検証している」は偽で実際は全て部分文字列 `contains` 等)。さらに実タスク 1 サイクルを完走させて機能検証(下記 MySQL バグ修正)。
  - **削除**: `micro-plan` / `test-writer` / `minimal-fix` / `regression-guard` / `tidy-after-green` の 5 agent。
  - **CLAUDE.md**: 指示 #5(委譲は独立性と広さのため。同じファイルを繰り返し読む作業はメイン)、#6(`jdtls-lsp` → `LSP`)、Development Process の TDD 表を更新。

- **`MySQLSchemaInfoProvider.buildKeyInfo` に Session 65 と同型のバグを発見・修正 — exported keys で子テーブルが静かに消える**(新 `/tdd-cycle` の実タスク検証を兼ねて 1 サイクル完走)
  - **発見の経緯**: Session 66 のドキュメント事実照合の副産物。Session 65 で `JdbcSchemaInfoProvider` を修正した際、**MySQL 側の近似コピーは手つかずのまま**だった。集約マップが `Map<String, ForeignKeyBuilder>` で素の `FK_NAME` をキーにしており、`buildExportedKeys` は `getExportedKeys(catalog, null, tableName)` を呼ぶため結果セットに複数の子テーブルの行が混ざる。
  - **MySQL 固有の到達条件**: MySQL は FK 制約名の一意性を**データベース単位**で担保するため、同一 DB 内の子テーブル同士は衝突しない。衝突するのは**異なるデータベースにある 2 つの子テーブルが同名制約を持つ**場合(MySQL はクロス DB の FK を許可するため正当な構成)。実測失敗は `["fk_child_remote"]` vs 期待 `["fk_child_local", "fk_child_remote"]` で、**`fk_child_local` が丸ごと消えていた**。
  - **修正**: `private record BuilderKey(String fkTableCat, String fkTableName, String fkName)` を導入。JDBC 版は `FKTABLE_SCHEM` をキーの第 1 要素にしているが、**MySQL はデータベース名をカタログ列に入れ `FKTABLE_SCHEM` を null にする**ため、そのまま移植すると第 1 要素が常に `""` になり意味を成さない。よって `FKTABLE_CAT` に機械的に読み替えた。併せて `if (fkName == null) fkName = "";` を既存の `nullToEmpty(...)` に寄せた(`BuilderKey` が NullAway 下で非 null を要求するため)。
  - **`""` バケット問題は MySQL では到達しない**: JDBC 側に残る「同一子テーブル上の複数の無名 FK 制約がマージされる」課題は、**InnoDB が FK 名を必ず `<table>_ibfk_N` で自動生成する**ため MySQL では再現しない。
  - **テスト**(`MySQLSchemaInfoProviderTest`、Testcontainers MySQL 8.0、計 10 本 green): `shouldReportOneExportedKeyPerChildTableWhenConstraintNamesCollide`。**root 接続が必須** — Testcontainers の `test` ユーザーは 2 つ目のデータベースを作成できず、かつ `information_schema` は権限でフィルタされるため、非 root で provider を走らせるとクロス DB の子テーブルがそもそも見えない。
  - **⚠️ リリース時の注意点**: **bugfix(patch bump 相当)**。Session 65 と同様、クロス DB で同名 FK 制約を持つ構成では `## Exported Keys` セクションの行数が増える(欠落していた子テーブルが現れる)。
  - **既知の残課題**: (1) クロス DB の子テーブルへの Markdown リンクが切れる — `referencedSchema` が `""` になり `JdbcMarkdownGenerator.resolveReferencedSchema` が現在スキーマにフォールバックするため、存在しないページを指す。この形は修正前から存在したが、修正により該当行が増える。ER 図は `known` に無いターゲットを除外するので無傷。(2) `FKTABLE_CAT` が `FKTABLE_NAME` より効くのは「異なる DB に**同名**のテーブルがある」場合のみで、現テストはそれを区別していない。

### 2026-08-20 (Session 72)
- **`--env`(`environments/<name>.yaml` オーバーレイ)を全コマンドに適用し、存在しないオーバーレイ名をエラーにした**
  - **動機**: 利用者報告 #5「`--env` を変えても履歴の `environment_id` が変わらない」の切り分け過程で、`--env` 自体が**一部の経路にしか繋がっていない**ことが判明した。migraphe には直交する 2 系統があり、**target 系統**(`targets/*.yaml`。Java の `Environment`/`EnvironmentId` はこの系統を指す。名前は歴史的経緯)が「接続先そのもの」、**environment 系統**(`environments/*.yaml` + `--env`)は「設定値のオーバーレイ」でしかない。target は `--env` によって**中身が変わるが名前は変わらない**。この用語の衝突が誤解の温床になっていた。
  - **(1) `generate` / `validate` が `--env` を無視していた**: `GenerateCommand` が `ExecutionContext.load(baseDir, registry, Collections.emptyMap())` を呼んでいた — **3 引数版が 2 つあり、第 3 引数が `variables` の方**を掴んでいたため envName が常に null。`ConfigValidator.validate(Path)` はそもそも envName を受け取っていなかった。`Main.java` の「The generate command loads its own configuration」というコメントも実態を説明していなかったので書き直した。
  - **(2) タイポが黙殺されていた**: `YamlFileScanner.findEnvironmentFile` はファイル不在時に null を返し、`ConfigLoader` がそれを「オーバーレイなし」として続行していた。`migraphe up --env prodction` がベース設定で**成功してしまう**。→ `ConfigLoader.loadConfig` で `envName != null && envFile == null` を `ConfigurationException` にした。メッセージには探索パスと**利用可能なオーバーレイ名の一覧**を含める(`YamlFileScanner.listEnvironmentNames` を追加)。`envName == null`(`--env` 未指定)は従来どおり。
  - **(3) Gradle に概念が無かった**: `MigrapheExtension.getEnv()` を追加し、`AbstractMigrapheTask` に `@Input @Optional Property<String> getEnv()` と `@Option(option = "env")` を置いて 5 タスク全部に継承させた。優先順位は extension `env` < `-Pmigraphe.env` < `--env`。**extension は `set` ではなく `convention` で束縛**している — `set` にすると extension 未設定時でも「明示的に設定済み」となり `-P` フォールバックが死ぬため。
  - **`validate` は例外ではなく検証エラーとして報告する**: validate は問題を積み上げる設計なので、オーバーレイ不在も 1 件の検証エラーにする。加えて**オーバーレイ適用後の実効 `type`** をプラグイン解決に使うようにした(そうしないと `up` が弾く設定を `validate` が通してしまう)。コンソール出力はエラー文字列のパス接頭辞でグルーピングされるため、`environments/<name>.yaml:` 接頭辞と専用チェックステップを追加。
  - **⚠️ 破壊的な挙動変更**: 存在しない `--env` 名は**エラーで停止**する(従来は黙って無視)。`environments/` を持たないプロジェクトで `--env` を渡していた場合に影響。回避策は `--env` を外すか、該当ファイルを作ること。
  - **意図的にやらなかったこと**: 履歴の分割キーは **target 名のままにした**。`profile` 列を足すと「2 つのオーバーレイが同じ物理 DB を指す」正当なケースで誤って分割し再適用を招く。そもそも静かな取りこぼしは `history.target` が**環境間で共有された DB** を指す場合にしか起きず、その構成は `docs/USER_GUIDE.md` で非対応として明文化した。
  - **テスト**(+12、計 1,121 本 green): `ConfigLoaderTest`(不在エラー / 利用可能名の列挙 / `--env` 未指定は従来どおり)、`ConfigValidatorTest`(不在を検証エラーとして報告 / オーバーレイの type で検証 / オーバーレイが type を直すケース)、`GenerateCommandTest`・`ValidateCommandTest`・`MainTest`(配線と実際の値の適用)、`MigrapheValidateTaskFunctionalTest`(`--env` / `-P` / extension の 3 経路)。既存の `MainTest.loadContextShouldPassEnvOptionToExecutionContextLoad` は旧挙動(オーバーレイ不在でも成功)に依存していたため、実ファイルを置いて**値が適用されること**を確認する形に強化した。**手動ミューテーションで検証**: envName を無視する / `typeOverride` を無視する / `-P` 経路を削る、の 3 パターンで対応するテストだけが落ちることを確認。
  - **ドキュメント**: `docs/USER_GUIDE.md` に「target 系統と environment 系統は別物」の表と、履歴が target 名で分割されること・履歴 DB を環境間で共有しないことを追記。CLI の usage は `--env` を "Common options" に格上げ。

### 2026-08-20 (Session 71)
- **実行履歴 ID を UUIDv7 にして順序不定を解消し、`environment_id` 列を `target_id` にリネーム**（PR #55 の機構の上に構築）
  - **順序の背景**: `wasExecuted()` / `findLatestRecord()` は `ORDER BY executed_at DESC LIMIT 1` で「最新」を決めていたが、同一ノードの複数レコードが同じ時刻を持つと勝者が不定になる。そして MariaDB では日常的にそうなる: Connector/J はサーバのバージョン文字列 `5.5.5-10.1.48-MariaDB` を見て「MySQL 5.6.4 未満＝小数秒非対応」と判定し、**クライアント側で小数秒を切り捨てる**。列が `TIMESTAMP(6)` でも実測で `micros=0`。接続プロパティ（`sendFractionalSeconds` / `useServerPrepStmts`）の4通りすべてで回避不可、MariaDB 公式ドライバなら保持されることも確認済みで、**原因はドライバのバージョン判定だけ**。結果、`down` 直後の `up`（CI やローカルの反復）が同一秒に入ると、ロールバック済みのノードを「適用済み」と**静かに**誤判定し得た。
  - **解法**: 単調増加列を足すのではなく、**`ExecutionRecord` の4つのファクトリが生成する ID を UUIDv4 から UUIDv7（RFC 9562）に変更**した。既に存在する `id` 主キーが生成順に並ぶようになるので、スキーマ変更ゼロでタイブレーカが手に入る。方言ごとに異なる自動採番構文（汎用 JDBC リソースでは移植可能に書けない）も不要になり、副次的に InnoDB の主キーが追記順になる。
  - **並び順は `executed_at DESC, id DESC` の複合**。`executed_at` を第1キーに保つのが要点で、旧バージョンが書いた行の ID はランダムな UUIDv4 だから、`id` 単独で並べると既存データの順序が壊れる。複合なら既存行は従来どおりに並び、**同一時刻のタイだけ**が ID で決まる。`executedNodes()` も `MAX(executed_at)` 一致方式から同じ規則の相関スカラサブクエリ（`ORDER BY h2.executed_at DESC, h2.id DESC LIMIT 1`）に変更（Session 66 で入れたタイ時の緩い意味も解消され、`DISTINCT` も不要になった）。`allRecords()` は `executed_at, id` で安定化。
  - **`RecordIds` は `migraphe-api` の package-private**。`ExecutionRecord` の正準コンストラクタは任意の文字列を受け続けるので、独自 ID を渡す利用者は無傷であり、ID 形式を公開契約にしない。同一ミリ秒内の単調性は 12ビットの `rand_a` を専用カウンタとして使い（RFC 9562 §6.2 method 1）、溢れたら次ミリ秒を先借りする。**時計が巻き戻っても直前のタイムスタンプを保持してカウンタを進める**ので、プロセス生存中は狭義単調。残る62ビットの乱数がプロセス間の一意性を担う（カウンタでは担保できない）。
  - **列名のリネーム**: `environment_id` は一貫して**ターゲット名**（タスクの `target:` が指す `targets/` の定義）を格納しており、`--env` のオーバーレイ名が入ったことは一度もない（あれは設定値を上書きするだけで履歴には届かない）。`target_id` に改名した。
  - **これが検出SQLを必要とする最初のステップ**（`ALTER TABLE` に可搬な条件付き形式が無い）であり、Session 69 で先送りした課題が現実になった。**検出SQLは位置パラメータを持てるようになり、その全てに現在のスキーマが束縛される**（`Connection.getSchema()`、null なら `getCatalog()`）。H2 は `PUBLIC`、PostgreSQL は `public`、MySQL/MariaDB はスキーマ未設定でカタログ＝DB 名＝`table_schema` の値。これで汎用リソースでも**同一サーバの別 DB にある同名テーブルを誤検出しない**。
  - **リネーム文は方言別**: MySQL は `CHANGE COLUMN`（型を書き直す）— `RENAME COLUMN` は MySQL 8.0 / MariaDB 10.5.2 以降にしか無く、このリソースは 5.5 世代も対象だから。PostgreSQL は `RENAME COLUMN`。汎用 JDBC は移植性のため add / backfill / drop の3文。**インデックス名の `_env` 接尾辞は据え置き**: 改名にはさらに方言ごとに異なるステップが必要で 5.5 世代では表現できず、名前は内部的で誰も読まない。
  - **後方互換の注意**: この変更を挟んで**1つの履歴 DB に複数バージョンの migraphe を混在させないこと**（旧バージョンは `environment_id` を参照する）。API 側の `Environment` → `Target` 改名は別 PR。
  - **テスト**: +24（計 1,109）。順序は H2 / MariaDB 10.1 の両方で**両方向**（同一秒に UP→DOWN なら未適用、DOWN→UP なら適用済み）を検証し、`ORDER BY` から `id DESC` を外すミューテーションで両方向とも実サーバで落ちることを確認した（片方向だけでは物理順で偶然通る）。`executedNodes()` 側も同様に確認。リネームは旧形状のテーブルから既存行を保持したまま移行することを H2 / MariaDB 10.1（`CHANGE COLUMN` 経路）/ PostgreSQL で検証し、検出を常に真にするミューテーションで落ちることも確認。`RecordIds` は辞書順＝生成順、同一ミリ秒内の単調性、32仮想スレッド×500件の一意性、時計巻き戻し、UUID v7/variant の妥当性を単体で固定。別スキーマの同名テーブルを検出しないことも H2 で固定。

### 2026-08-20 (Session 70)
- **履歴スキーマの進化・移行機構を導入（検出SQLと適用SQLの組）**
  - **背景**: `initialize()` は方言別 DDL リソースを1本の文字列として読み、丸ごと1回の `stmt.execute()` に渡すだけだった。冪等性は `CREATE TABLE IF NOT EXISTS` にのみ依存し、バージョン管理も差分検出も ALTER 経路も無いため、**既存テーブルの形は永遠に変わらない**（リソースを書き換えても新規作成時にしか効かない）。今後 #3 チェックサム列 / #5 環境識別 / MariaDB 順序列を足すにあたり、移行の土台が必要になった。
  - **機構**: リソースを**ステップの列**として記述する形式に変更。`--@apply` が適用SQL群を導入して新しいステップを開始し、その前に置く `--@check` は**省略可能**な検出SQLを宣言する。`SchemaStepParser` が `SchemaStep(label, checkSql, applySql)` に変換し、`initialize()` が順に回して1文ずつ実行する。検出SQLがあり**1行以上返せば適用済み**としてスキップ、無ければ常に適用する。
  - **検出SQLは意図的に省略可能であり、出荷する3リソースはいずれも使っていない**（レビューでの設計変更）。出荷ステップは全て「オブジェクトを作る」ものであり、`IF NOT EXISTS`（`CREATE TABLE` は MySQL/MariaDB/H2/PostgreSQL 9.1+、`CREATE INDEX` は PostgreSQL 9.5+）が既に条件付き作成を表現でき、しかも**別スキーマの同名テーブルと混同しようがない**。作成用の検出SQLは「このオブジェクトが**ここに**あるか」を答える必要があるが、汎用 JDBC リソースはそれができない: `type="jdbc"` の全 DB で共有され、H2・MySQL・PostgreSQL を貫く「現在のスキーマ」式が存在しない（`SCHEMA()` は H2 と MySQL では通るが PostgreSQL を壊す）。非修飾の `UPPER(table_name)` 比較では**同一 MySQL サーバの別データベースにある `migraphe_history` にヒットし、作成ステップがスキップされてテーブルが作られないまま INSERT が落ちる**。よって方針は「**作成は `IF NOT EXISTS` に任せ、検出は可搬な条件付き形式が無い変更のために取っておく**」— 主に `ALTER TABLE ... ADD COLUMN`（MariaDB と PostgreSQL には `IF NOT EXISTS` があるが **Oracle MySQL には無い**）。将来の検出SQLのスキーマ修飾（`conn.getCatalog()` / `getSchema()` を位置パラメータで束縛する案）は、最初の列を足す PR で決める。
  - **バージョン表を持たない理由**: 冪等性が構造的に保証され、記録されたバージョン番号と実体がずれ得ない。途中で失敗しても次回コマンドで止まった所から再開する。DDL を手で管理したい利用者は先に流しておけば `IF NOT EXISTS` か検出SQLがステップを no-op にするので、`auto-migrate` 相当の設定キーは不要（逃げ道が機構自体に内在する）。型変更ステップも出荷しない: `id VARCHAR(255)` が問題になるのはインデックスキーのときだけで、既存テーブルは上限 3072 バイトの環境で作られている。
  - **検出SQLの制約**: テーブル不在でも実行できる必要があるため `information_schema` / `pg_indexes` を見る。**検出SQLの失敗は「未適用」に丸めず伝播させる**（権限エラーや接続断を未適用と解釈すると、盲目的な DDL 実行に化ける）。
  - **並行実行**: 適用が失敗したら検出をやり直し、既に適用済みなら**飲み込む**（競合プロセスが同じステップを適用したケース）。再検出自体が失敗した場合は元の例外を suppressed 付きで投げる。検出SQLを持たないステップでは再検出が「未適用」を返して失敗が伝播するが、これは正しい（競合は `IF NOT EXISTS` が既に吸収している）。方言別ロックは持ち込まない。
  - **全コマンド共通経路**: `up` / `down` / `status` はいずれも従来から無条件で `initialize()` を呼んでおり、`status` は既にテーブルを作っていた。よってステップ適用を加えても新しい性質は生まれない。将来 `ORDER BY` が新列を参照するステップが入っても `status` が壊れない利点もある。
  - **後方互換**: ディレクティブを1つも含まないリソースは**無条件の1ステップ**として扱うので、公開コンストラクタ `JdbcHistoryRepository(env, path)` に独自 DDL を渡している外部プラグインはそのまま動く。逆に、最初のディレクティブより前に SQL があるリソースは**黙って捨てずにエラー**にする。
  - **副次的な利点**: PostgreSQL はテーブルと各インデックスを別ステップに分けた。3文を1回の `execute()` に渡していた（PG ドライバが複数文を許すので動いていた）状態が解消され、1文ずつ実行される。診断メッセージが失敗ステップを名指しでき、**手で削除したインデックスが次回実行で自己修復**する（常に実行＋`IF NOT EXISTS`）。
  - **ラベル規則の明確化（挙動変更2件）**: `--@check` / `--@apply` のどちらがラベルを宣言してもよく、宣言したほうを採る。両方が宣言した場合は**一致していなければ例外**（不変条件2）。従来は `--@check` が組を開くと `--@apply` 側のラベルを黙殺していたため、**(a) `--@check`（無名）+ `--@apply B` のラベルが `step N` から `B` に変わり**、**(b) `--@check A` + `--@apply B` は A を採って B を捨てていたのが例外になる**。パースは組を機械的に作るだけでラベルを一切見ない（`--@check` は常に新しい組を開き、`--@apply` は現在の組の空いている apply 枠を埋める。埋まっていれば新しい組を開く）。**ラベルの一意性は要求しない** — 別々の組が同じラベルを持ってよい。`label` は例外メッセージ (`Failed to apply schema step '<label>'` / `Failed to detect schema step '<label>'`) にのみ現れ、永続化も比較もされないので、一意性を強制しても得るものが無く、正しく書けているリソースを弾くだけだから。不変条件4つとラベル規則は `SchemaStepParser` のクラス Javadoc に明記した。
  - **パーサの構造整理（振る舞い不変）**: `label == null` / `hasCheck` / `inApply` の3つの状態変数を `enum Section { NONE, CHECK, APPLY }` 1つ＋`@Nullable StringBuilder check`（null ⇒ `--@check` 未出現）に畳んだ。`containsDirective` による先読み1パスと後方互換の特例分岐を両方削除し、「一度も `NONE` を出なかった＝ディレクティブが無かった」ので EOF 時に pending をそのまま無条件ステップにする形にした。ヘッダの trivia 検証は遅延（行のリストを溜めて後で検証）をやめ、`NONE` 中に非 trivia 行が来た時点で記録し `NONE` を出る瞬間に判定する。1行の解析は `record Directive(Kind, @Nullable String label)` を返す1回に集約し、「未宣言」を空文字ではなく `null` で表現するようにした（空文字のままだと素の `--@check` + 素の `--@apply` を「両方宣言あり」と誤判定してしまう）。
  - **テスト**: 31本追加、計 **1,085本** green。`SchemaStepParserTest`(22) はマーカー無しのフォールバック、`--@apply` 単独（検出SQL無し）ステップ、`--@apply` 連続時の分割、検出有り／無しの混在、ヘッダコメント無視、ラベル規則6種（check 側／apply 側／両方一致／両方不一致で例外／位置ベース既定／別ステップ間の重複許可）、不正リソース6種を固定。境界規則のうち3つ（`--@check` 連続、`--@check` の本文が空、`--@apply` の本文が空）は構造を触る前に特性テストとして固定した（3つ目は既存テストのどれからも到達していない分岐だった）。`JdbcHistoryRepositorySchemaStepsTest`(6, H2) は**テスト用リソース**で検出機構を維持検証: 検出によるスキップ／適用／**競合時の飲み込み**／再検出でも未適用なら伝播／検出SQL失敗の伝播、および出荷リソース（検出SQL無し）の冪等性。飲み込み分岐は「同じ `CREATE TABLE` を2文並べたリソース」で決定的に再現した（1文目が成功し2文目が競合プロセスと同じ失敗をする）。MariaDB 10.1 と PostgreSQL には「`initialize()` を2回呼んでもエラーにならない」冪等性テストを置き（出荷リソースが検出SQLを持たなくなったため、検出SQL検証テストから置き換え）、PG では「インデックスを落として再 initialize すると再作成される」自己修復も検証。4方言（H2 / MySQL 8.0 / MariaDB 10.1 / PostgreSQL 16）すべて green。
  - **検証の過程で見つけた自作のテスト不備**: H2 の in-memory DB に `DB_CLOSE_DELAY=-1` を付け忘れており、接続クローズでスキーマが消えるため「検出できたステップはスキップされる」テストが**誤った理由で PASS** していた。修正後、`isApplied` を常に false にする手動ミューテーションで3本が落ちることを確認して偽陽性でないことを担保した。
### 2026-08-20 (Session 69)
- **生成物の階層からジェネレータ名を落とし、`index.md` の見出しを `# <name>` にした**(MariaDB 利用者からの報告 #6)
  - **問題**: Markdown アウトプットプラグインは詳細ページを `<output-dir>/<generators[].name>/<schema>/` に書き、`index.md` の見出しを `# Database: <generators[].name>` にしていた。`name: schema-docs` と設定した利用者の生成物が `docs/schema/schema-docs/readingfarm/tables/…` / `# Database: schema-docs` になる。**1 つの YAML キーが「`--name` のフィルタキー」「ディレクトリの名前空間」「DB ラベル」の 3 役を兼務**していた。リポジトリ自身のサンプル設定でも同じ症状が再現していた。
  - **パスの役割を外す**: `ProjectConfig.GeneratorSection.source()` は**単数**(`SourceSection` を 1 つ返し、`type` / `target` も単数の `Optional<String>`)。つまり **1 generator = 1 source = 1 target = 1 DB** で、name ごとの名前空間は構造上つねに 1 要素しか持てない。さらに複数の generator を同じ `output-dir` に向けても `index.md` は `output-dir` 直下に書かれるため**後勝ちで上書き**され、集約用途としても成立していなかった。名前空間は `output-dir` で足りる。
  - **タイトルの役割は残し、枕詞を外す**: 見出しは `# Database: <name>` から **`# <name>`** に変更。`name` は利用者が自由に書けるラベルなので、その前に `Database: ` と決めつけるのが誤りだった(報告が「見出しも変」と言っていた原因は `name` の値ではなくこの枕詞)。
    - **`source.target` を見出しに使う案は却下**した。target id は**接続先の識別子**であってドキュメントのタイトルではない。実際このリポジトリのサンプルは `target: mysql` / `target: pg` であり、`# Database: mysql` はタイトルとして意味を成さない。
    - `name` は必須項目なので、**target 不在時のフォールバックという概念自体が不要**になった。結果として **本変更の公開 API 追加はゼロ**(`OutputContext` は無変更)。
  - **`name()` → `title()` の改名**: `JdbcMarkdownGenerator` のフィールドとアクセサを改名した。リポジトリ内の 2 つのサブクラス(MySQL / PostgreSQL)は `name()` を**パスのプレフィックス構築にしか使っていなかった**(全 7 箇所)。名前を据え置くと外部のサブクラスがそのままパスに前置し続け、**基底クラスと矛盾したレイアウトを静かに出力**しうるため、コンパイルエラーで気付ける形にした。`databaseLabel()` ではなく `title()` にしたのは、見出しの出所が `name` に戻った以上「データベースのラベル」は実態と合わないため。
  - **相対リンクの深さ**: FK 相互リンク `../../<schema>/tables/<t>.md` は**変更不要**(リンク元・リンク先が同じだけ 1 段浅くなるため)。一方、ER 図省略時のインデックスへのリンクは `../../../index.md` → `../../index.md` の修正が必要だった。この種の見落としを潰すため、**生成された全 Markdown を走査して各相対リンクの実ファイル存在を検証する** `everyRelativeLinkResolvesToAnExistingFile` テストを追加した(ER 図省略の分岐を通る fixture を使用)。このテストは変更前にも通る特性テストで、Red ではなく変更中の `../` 付け替え漏れを捕まえるガードとして機能した(実際に検出させた)。
  - **テスト**(3 本追加、全 1,054 テスト green): テーブル/ビューがスキーマ直下に出ること、`index.md` のリンクが 1 段浅くなること、全相対リンクの健全性。既存の見出しアサーション 3 箇所を `# <name>` 形式へ、旧レイアウト前提のアサーション(jdbc 47 / MySQL 13 / PG 5 箇所ほか)を更新した。
  - **サンプル生成物について**: `.gitignore` に `sample/**/docs/` があり、サンプルの生成物は**コミットされていない**。再生成やパスの付け替えは不要。
  - **検証**: `./gradlew clean build --warning-mode all` で ErrorProne/NullAway 警告ゼロ、全モジュール green(1,054 テスト)、spotless 適用済み。
  - **⚠️ リリース時の注意点**:
    - **破壊的変更(出力パス)**: 既存利用者の生成物のパスが 1 段浅くなる。既存の `<output-dir>/<name>/` ディレクトリは**手で削除**したうえで再生成が必要。生成物を VCS に入れている場合は差分が大きくなる。
    - 生成物を外部サイトにホストしている場合、**既存 URL がすべて変わる**。
    - **見出しの文言が変わる**(`# Database: foo` → `# foo`)。見出し文字列に依存した後処理スクリプトがあると壊れる。
    - **`JdbcMarkdownGenerator.name()` が消滅**(`title()` へ改名)。同クラスを継承した外部プラグインはコンパイルエラーになる。公開 API(`migraphe-api`)の変更は無い。

### 2026-08-20 (Session 68)

- **`mysql-markdown` のルーチン出力が空だった問題を修正 — 引数表と定義本体を出力し、PostgreSQL 側の関数本体も対称化**(MariaDB 利用者からの報告 #4)
  - **バグの本質**: `MySQLSchemaInfoProvider.extractRoutines()` は `information_schema.PARAMETERS` を**一度も引いておらず**、`MySQLRoutineInfo.parameterList` に**空文字をハードコード**していた(record の Javadoc にも "currently always empty" と明記されていた = 意図的な未実装)。加えて `ROUTINE_DEFINITION` を SELECT していなかったため定義本体も存在しなかった。結果、ルーチン詳細ページには `| Parameters | |` という空欄行だけが出て、本体セクションは無かった。報告者環境では DB 側に情報がある(parameters 7 件 / routine_definition 22,291 文字)。
  - **引数の取得**: `information_schema.PARAMETERS` を `WHERE SPECIFIC_SCHEMA = ? AND ORDINAL_POSITION > 0` で引き、`RoutineKey(schema, name, type)` レコードでグルーピング。
    - **`ROUTINE_TYPE` をキーに含めるのが必須**: MySQL はプロシージャと関数を別名前空間に持つため**同名の PROCEDURE と FUNCTION が共存できる**。名前だけでキーイングすると両者の引数リストがマージされる(Session 65 で直した FK 集約バグと同型)。手動ミューテーション(キーから型を落とす)で該当テストが `["f1", "p1", "p2"]` と混ざって落ちることを確認済み。
    - **`ORDINAL_POSITION > 0` フィルタ**: FUNCTION は戻り値を `ORDINAL_POSITION = 0`(`PARAMETER_MODE` / `PARAMETER_NAME` が NULL)の行として報告する。引数ではないので SQL 側で除外する。戻り型は従来どおり `ROUTINES.DTD_IDENTIFIER` 由来の `Data Type` 行で出る。
    - **`DTD_IDENTIFIER` の値はサーバ差がある**(MariaDB 10.1 は `int(11)`、MySQL 8.0 は `int`)。テストは型文字列を固定せず「非空であること」だけを検証する。
  - **定義本体**: `ROUTINES` の SELECT に `ROUTINE_DEFINITION` を追加。**権限が無いと NULL になる仕様**(MySQL 8.0.20+ は `SHOW_ROUTINE` 権限、5.x は `mysql.proc` への SELECT)なので、null / 空白ならセクションを出さない(空の見出しを出さない)。
  - **PostgreSQL の対称化**: `PostgreSQLFunctionInfo` に `@Nullable String definition` を追加し、抽出クエリに `p.prosrc` を追加。**`pg_get_functiondef()` は使わない** — CREATE 文全体を返せる代わりに集約関数・ウィンドウ関数でエラーになるため、MySQL の `ROUTINE_DEFINITION` と同じ「本体だけ」のセマンティクスになる `prosrc` を選んだ。**引数は構造化しない**(`pg_get_function_arguments()` の 1 行文字列を維持) — サーバが既定値 / VARIADIC / OUT を正しく整形した文字列を分解するのは回帰リスクが高い。MySQL は表・PG は 1 行という非対称は意図的。
  - **共通化**: コードフェンス生成は `JdbcMarkdownGenerator.appendDefinitionSection(StringBuilder, @Nullable String)` に `protected static` で置き、MySQL / PostgreSQL 両ジェネレータが共有する。**フェンスは本体中の最長バックティック連より 1 本長く**するため、本体が Markdown フェンスを含んでいてもブロックが早期終了しない。引数表のセルは `|` と改行をエスケープ(既存の `formatIndexRemarks` の慣習に倣う)。
  - **破壊的変更**: `MySQLRoutineInfo.parameterList` (String) → `parameters` (`List<MySQLParameterInfo>`)、および `definition` の追加。`PostgreSQLFunctionInfo` にも `definition` を追加。**いずれも既存の引数個数のコンビニエンスコンストラクタを維持**したため、`MySQLRoutineInfo` の 5 番目の引数を `List.of(...)` に変える以外の呼び出し側修正は不要(PG は完全に後方互換)。
  - **テスト**(11 本追加、全 1,051 テスト green):
    - `MySQLSchemaInfoProviderTest`(Testcontainers `mysql:8.0`)4 本 — IN/OUT/INOUT の位置・モード・名前、FUNCTION の戻り値行が除外されること、`ROUTINE_DEFINITION` の取得、**同名 PROCEDURE / FUNCTION の引数が混ざらないこと**。
    - `MySQLMarkdownGeneratorTest` 5 本 — `## Parameters` 表、`## Definition` のフェンス済みブロック、引数も本体も無いときにセクションを出さないこと、本体が ``` を含むときフェンスが 4 本に伸びること、`|` を含む型(`enum('x|y')`)のエスケープ。
    - `PostgreSQLSchemaInfoProviderTest` / `PostgreSQLMarkdownGeneratorTest` 各 1 本 — `prosrc` の取得と `## Definition` の出力。
  - **検証**: `./gradlew clean build --warning-mode all` で **ErrorProne/NullAway 警告ゼロ**、全モジュール green(1,051 テスト)、spotless 適用済み。
  - **⚠️ リリース時の注意点**:
    - **minor bump 相当**: 設定を変更していない既存ユーザーの生成物が変わる(ルーチン詳細ページに `## Parameters` と `## Definition` が増え、プロパティ表からは空欄だった `| Parameters | |` 行が消える。PG の関数ページには `## Definition` が増える)。
    - **公開 record のコンポーネントが変わる**ため、`MySQLRoutineInfo` をカノニカルコンストラクタで直接構築している外部コードはコンパイルエラーになる(`parameterList()` アクセサも消滅)。
    - 定義本体を出力するようになるため、**ルーチン本体に機密情報を書いているプロジェクトでは生成ドキュメントの共有範囲に注意**が必要。
    - 22,291 文字級の本体でも Markdown としては問題ないが、ページサイズは本体の長さに比例して増える(ER 図と違いレンダラー側の上限には当たらない)。

### 2026-08-20 (Session 67)
- **MySQL/MariaDB 5.5 系で履歴テーブルが作成できない問題を修正 + `executedNodes()` から window 関数を除去**(利用者報告 #1)
  - **報告内容**: MariaDB 5.5 で `migraphe_history` を作れない。`KEY (node_id, environment_id)` が utf8mb4 の `VARCHAR(255)`×2 = 2040 バイトで InnoDB の 767 バイト制限を超過する。
  - **違反は 2 箇所だった**: 報告にあった複合インデックス(2040 バイト)のほかに、**`id VARCHAR(255) PRIMARY KEY` = 1020 バイト**も超過しており、DDL 内の定義順ではこちらが先に失敗する。MySQL 5.7+ / MariaDB 10.2+ では DYNAMIC 行フォーマットが既定で上限が 3072 バイトになるため、どちらも 5.5 世代でしか露出しない。
  - **修正(案1: utf8mb4 維持)**: 識別子列の**文字セットは utf8mb4 のまま**、インデックス対象の長さだけを制限した。
    - `id VARCHAR(64)` — 値は常に `UUID.randomUUID().toString()`(36 文字固定)で、コード全体を検索しても `WHERE id = ?` は存在せず読み出し専用のため、狭めても実害がない。
    - `INDEX idx_migraphe_history_node_env (node_id(100), environment_id(60))` = 640 バイト、`INDEX idx_migraphe_history_env (environment_id(60))` = 240 バイト。`node_id` / `environment_id` の**列幅は `VARCHAR(255)` のまま据え置き**(格納する値を壊さない)。
    - プレフィックスインデックスでも等価検索は正しく動く(MySQL がプレフィックスで絞ってから行の実値を再照合する)。実測 `EXPLAIN`: `type=ref, key=idx_migraphe_history_node_env, key_len=644, rows=1`。
  - **`CHARACTER SET ascii` 案(報告者の提案)を却下した理由**: `node_id` は `TaskIdGenerator` が `tasks/` 配下のファイルパスから生成するため**非 ASCII になり得る**(`tasks/ユーザ作成.yaml` → `ユーザ作成`)。実機検証の結果、(a) 非 strict モード(5.5 系の既定に近い)では INSERT が **`Warning 1366` だけで通り値が壊れる**、(b) utf8mb4 接続のクライアントから `WHERE node_id = ?` に非 ASCII 値を渡すと **`ERROR 1267 Illegal mix of collations`** で検索自体が落ちる。510 バイトに収まる利点より静かな破損リスクが重い。
  - **移行処理は入れない**: `initialize()` は `CREATE TABLE IF NOT EXISTS` 一発なので、既存テーブルは DDL を変えても無影響(新規作成のみ修正が効く)。旧スキーマの広い列幅は害がないため、バージョン検知 + ALTER の事故リスクを避けた。
  - **汎用 JDBC DDL も併せて修正**: `migraphe-plugin-jdbc` 側の `id VARCHAR(255)` も同じ理由で 64 に狭めた(`type="jdbc"` + MySQL 5.5 では PK 単体で 767 違反になる)。PostgreSQL 側は `TEXT` なので変更不要。
  - **`executedNodes()` の window 関数を除去**: `ROW_NUMBER() OVER (PARTITION BY node_id ORDER BY executed_at DESC)` は MySQL 8.0+ / MariaDB 10.2+ 専用で、5.5 世代では `ERROR 1064`(構文エラー)になる。相関サブクエリ `h.executed_at = (SELECT MAX(h2.executed_at) ...)` + `SELECT DISTINCT` に書き換え、H2 / PostgreSQL / MySQL / MariaDB で共通に動く形にした。**タイ時の意味は意図的に変わる**: 同一 node_id で `executed_at` が最大値タイのとき、`ROW_NUMBER` 版は任意の 1 行を選んでいたが、新実装はタイ行のいずれかが成功 UP なら適用済みと判定する。`HistoryRepository.executedNodes` は core/CLI/Gradle から呼ばれておらず(`up`/`down`/`status` はすべて `wasExecuted` 経由)、影響は直接 API を叩く利用者のみ。
  - **テスト**(`MariaDBLegacyCompatibilityTest`、4 本 green): `mariadb:10.1` を使う。**`mariadb:5.5` は arm64 イメージが無い**が、10.1 は `innodb_file_format=Antelope` / `innodb_large_prefix=0` が既定で 767 制限を再現し、window 関数も未実装(10.2 で追加)で、しかもサーバ自身が `5.5.5-10.1.48-MariaDB` と申告する。つまり**1 コンテナで両方の不具合を再現できる**。`MariaDBContainer` ではなく `MySQLContainer` にイメージを差し替えて使っているのは、`jdbc:mysql://` URL を得るため(`MySQLEnvironment` はドライバが MySQL 固定)。修正前の実測失敗は `ERROR 1071 Specified key was too long` と `ERROR 1064`。サーバが実際に 767 制限を強制していることを確認する canary テスト(`SELECT @@innodb_large_prefix` = 0)も置いた。非 ASCII の `node_id` 往復テストで utf8mb4 維持の判断を固定。
  - **⚠️ 副産物として発見した別バグ(今回は未修正)**: **MariaDB では `executed_at` の秒未満が失われる**。Connector/J はサーバのバージョン文字列で小数秒送信の可否を決めるが、MariaDB は自身を `5.5.5-10.1.48-MariaDB` と申告するため、ドライバが「MySQL 5.6.4 未満 = 小数秒非対応」と判断してクライアント側で切り捨てる。列が `TIMESTAMP(6)` でも実測で 3 行すべて `micros=0`(約 20ms 間隔の INSERT)。結果として `wasExecuted()` の `ORDER BY executed_at DESC LIMIT 1` は、同一秒内に UP と DOWN が並ぶと **MariaDB では既に非決定的**。恒久対策には挿入順を表す単調増加列(スキーマ変更 + 移行)が必要なため今回のスコープ外とし、テスト側は明示的な秒単位タイムスタンプを書いて壁時計順序に依存しない形にした。
  - **リリース時の注意点**: bugfix(patch bump 相当)。既存テーブルには一切触らないため、既存環境の挙動は `executedNodes()` のタイ semantics を除いて不変。

### 2026-08-20 (Session 66)
- **MySQL 方言の文分割が `DROP TABLE IF EXISTS` を多数含むスクリプトで指数爆発する不具合を修正**(利用者からの報告 #2「down が文数の多いタスクでハングする」)
  - **症状**: MariaDB 利用者から「83 文の `DROP TABLE IF EXISTS` を持つ down タスクが『Executing rollback...』から返らない」との報告。同タスクの up(83 文の `CREATE TABLE`)は 1.1 秒、7 文の DROP は 77ms、手動実行は 0.14 秒。autocommit の有無・`--all` の有無・MariaDB 5.5/11.4 のいずれでも再現。**DB に到達する前の文分割で詰まっていた**ため、接続設定やサーバ側の要因ではない。
  - **原因**: `MySqlGrammar.block()` の `ifBlock = seq(keyword("IF"), body, keyword("END"), ws, keyword("IF"))` が `DROP TABLE **IF** EXISTS` の `IF` にマッチし、`body = many(content)` が対応する `END` を探して入力末尾まで走査してから失敗する。ところが `content` に `ref(block)` が含まれるため、**走査中に出会う後続の `IF` ごとに同じ全走査を再帰的にやり直す**。偽 `IF` が k 個あると T(k) = n + ΣT(j) となり **O(2^k)**。実測で 2 文増えるごとに約 4 倍(n=22 で 9.7 秒)、n=83 は事実上ハング。
  - **重要**: **文法の判定結果自体は正しかった**。`END IF` が無いので偽 `IF` はきちんと棄却され、`BEGIN ... DROP TABLE IF EXISTS tmp; ... END` も 1 文と認識できていた。**壊れていたのはコストのみ**。
  - **修正**: `SqlParsers.memoize(SqlParser)` を公開コンビネータとして追加し、`MySqlGrammar.block()` が組み立てたブロックパーサ(= `ref` が指す再帰参照そのもの)をラップした。パッカラート方式で位置ごとの結果を 1 度だけ計算する。**判定は定義上まったく同一**(パーサは (入力, 位置) の純関数)なので、認識されるスパンは一切変わらない。
    - **実装**: `MemoizingParser`(private static final class)が `@Nullable Memo memo` フィールドに直近入力ぶんの表を持つ。`Memo` は `final String sql` + `final int[] results`。
    - **番兵は `UNCOMPUTED = -2`**(レビュー指摘により当初のバイアス加算方式から変更)。`SqlParser.parse` の戻り値の定義域は `{-1} ∪ [0, sql.length()]` なので `-2` は決して有効な結果にならない。表を `-2` で先に埋めておけば**結果を素のまま格納**でき、読み書きごとの `+2` / `-2` も定数 2 つも不要になる。`parse` の戻り値契約を広げるとこの前提が壊れる旨を Javadoc に明記した。
    - **先埋めは `Memo` のコンストラクタ内で完了させる必要がある**(作法ではなく正しさの要件)。final フィールドの凍結(JLS 17.5)が保証するのはコンストラクタ完了時点の配列内容までなので、公開後に埋めると競合読者が既定値 `0` を観測しうる。バイアス方式では `0` は「未計算」を意味して安全だったが、`-2` 方式では **`0` は「位置 0 でマッチし何も消費しなかった」という有効な結果に化ける**。
    - **キャッシュ無効化に `String.equals` を使う理由**: 同一オブジェクトなら `String.equals` が内部で `this == other` により短絡するので実質 O(1)。かつ**内容が等しい別インスタンスでキャッシュを再利用しても健全**(パーサは内容の純関数)。`==` による参照比較は ErrorProne の `ReferenceEquality` に触れるため避けた。
    - **`ThreadLocal` を使わなかった理由**: 当初 `ThreadLocal` 案で実装したが ErrorProne の `ThreadLocalUsage`(ThreadLocal は static フィールドに置くべき)に触れた。`@SuppressWarnings` を使わず根本対応するため、**final フィールドによる安全公開に依拠した良性データ競合(racy single-check)**へ変更した。`Memo` のフィールドが final なので JLS 17.5 により競合読者が半端な表を観測することはなく、委譲先が純関数なのでキャッシュミスは「同じ値の再計算」で済む。結果的に ThreadLocal より単純・高速でメモリも少ない。
  - **効果(修正後の実測、`DROP TABLE IF EXISTS` × n)**: n=22 が 9,720ms → **2.8ms**、n=83 がハング → **6.0ms**、n=300 が 46.4ms、n=1000 が 426.7ms。
  - **残存する最悪計算量**: O(文字数 × 偽ブロック開始キーワード数)。指数は消えたが線形ではない(上表の n=1000 が該当)。真に線形化するには「ブロック開始キーワードを文頭に限定する」文法変更(B 案)が必要で、ヒューリスティックの誤判定リスク検証を伴うため**別サイクルに分離**した。
  - **テスト(計 6 本追加、1,036 テスト green)**:
    - `MySqlGrammarTest` に `@Nested NonBlockIfKeyword` を追加(3 本)。`DROP TABLE IF EXISTS t0..t82;` が 83 文に分割されること、`CREATE TABLE IF NOT EXISTS` × 83 でも同様であることを `assertTimeoutPreemptively(Duration.ofSeconds(2))` で固定。修正前は 2 本とも `execution timed out after 2000 ms` で失敗。修正後は 16ms / 12ms。
    - 3 本目は characterization テスト: `CREATE PROCEDURE p() BEGIN DROP TABLE IF EXISTS tmp; SELECT 1; END` が 1 文であること。**偽 `IF` を棄却する既存の正しい挙動**を固定し、memo 化が意味を変えていないことを担保する。
    - `SqlParsersTest` に `memoize` の契約テストを 3 本追加。委譲先の結果をマッチ/非マッチ両方でそのまま返すこと、同一位置は 1 度しか計算しないこと(呼び出し回数カウンタで検証)、**入力が変わったらキャッシュを破棄すること**(`"BEGIN"` → `"BREAK"` → `"BEGIN"`。同じ長さなので、無効化が壊れると誤って一致を報告する)。
  - **up 側も同じ地雷を踏んでいた**: `CREATE TABLE IF NOT EXISTS` を 83 文使えば up でもハングする。報告者の up が 1.1 秒で済んでいたのは、その CREATE に `IF NOT EXISTS` が無かったため。down 固有の問題ではない。
  - **PostgreSQL 方言は無影響**: `PostgreSqlGrammar` はキーワードブロックを持たない(`BEGIN;`/`COMMIT;` を独立した文として分割するための意図的な設計)ため、そもそもこの経路に入らない。`StatementSplitter` / `standardRegion()` も未変更。
  - **⚠️ リリース時の注意点**: **bugfix(patch bump 相当)**。分割結果は変わらず、これまでハングしていた入力が返るようになるだけ。公開 API に `SqlParsers.memoize(SqlParser)` が 1 つ増えた(既存シグネチャの変更はなく、`SqlParser` インターフェースも未変更)。バージョン bump は session end のスコープ外(`migraphe-version-up` skill で明示的に実施)なので本 PR には含めていない。

### 2026-07-29 (Session 65)
- **`JdbcSchemaInfoProvider.buildKeyInfo` の潜在バグを修正 — exported keys で子テーブルが静かに消える問題**(Session 64 の将来課題 2 を消化)
  - **バグの本質**: `buildKeyInfo(ResultSet, boolean imported)` は `DatabaseMetaData.getImportedKeys()` と `getExportedKeys()` の**両方向を処理する共通ヘルパー**で、複合列 FK を 1 つの `JdbcForeignKeyInfo` に集約するための builder マップを **`FK_NAME` のみ**でキーイングしていた。`getExportedKeys()` の結果セットには**複数の異なる子テーブルの行が混ざる**ため、異なる子テーブルが同名の FK 制約を持つと同じ builder にマージされ、列が二重に追加されたうえ `referencedTable` が後続行で上書きされ、**子テーブルが 1 つ静かに消えていた**。「両方向を 1 つのヘルパーで扱う」構造ゆえに、集約キーが imported 側の前提(単一テーブル)のままで exported 側だけが壊れていた形。
  - **修正**: builder マップのキーを `private record BuilderKey(String fkTableSchem, String fkTableName, String fkName)` の複合キーに変更。`FKTABLE_SCHEM` / `FKTABLE_NAME` を `imported` 分岐の**外側**で `nullToEmpty(...)` 経由で読む。`ForeignKeyBuilder` クラス自体は未変更。
  - **imported 方向は no-op である根拠**: `getImportedKeys` は単一テーブルに対する呼び出しなので、JDBC 仕様上の契約として全行で `FKTABLE_SCHEM`/`FKTABLE_NAME` が同一値になる。スキーマ未対応 DB で `FKTABLE_SCHEM` が NULL のケースでも `nullToEmpty` で全行一様に `""` へ正規化されるため、複合キーは行をまたいで一致し集約挙動は変わらない。
  - **影響範囲は `exportedKeys()` を消費する箇所のみ** = Markdown ジェネレータの `## Exported Keys` セクション。**ER 図には影響しない** — 子孫方向の走査は imported FK の逆インデックスを使っており `exportedKeys()` を読まない(Session 64 の設計判断どおり)。
  - **テスト**(`JdbcSchemaInfoProviderTest`、H2 実 DB ベース、計 8 本 green):
    1. `getSchemaInfoReturnsExportedKeysForChildTablesInDifferentSchemasWithSameConstraintName` — バグ再現テスト。**H2 は制約名をスキーマスコープでユニーク管理するため同一スキーマ内に同名 FK 制約を作れない**。よって子テーブルを別スキーマ(`s1.child_a` / `s2.child_b`)に置き、共通の親 `PUBLIC.parent` を同名 `fk_shared` で参照させることで、スキーマ横断で返る `getExportedKeys` 上に `FK_NAME` 衝突を作った。修正前の実測失敗は `Expected size: 2 but was: 1` で、残った 1 件は `columns=[ID, ID]` / `referencedColumns=[PARENT_ID, PARENT_ID]` と列が二重化し `referencedTable=CHILD_B` に上書きされていた。
    2. `getSchemaInfoAggregatesMultiColumnForeignKeyIntoSingleEntry` — characterization テスト。複合主キー `parent_composite(a, b)` を 2 列で参照する `child_composite` を作り、複合キー化後も imported / exported 両方向で 2 行が 1 エントリに集約されることを固定。H2 は複合 FK の列を KEY_SEQ(宣言順)で返すため `containsExactly` で順序も固定。
  - **tidy**: `if (fkName == null) fkName = "";` の手書き正規化を既存の `nullToEmpty(...)` ヘルパーに寄せ、effectively-final のための `String finalFkName` 中間変数を削除(`k -> new ForeignKeyBuilder(k.fkName())`)。テスト側で 3 箇所重複していた全スキーマ横断のテーブル検索を private static ヘルパー `findTable(JdbcSchemaInfo, String)` に抽出。
  - **⚠️ リリース時の注意点**: **bugfix(patch bump 相当)**。ただし**同名 FK 制約を持つ複数の子テーブルが存在するスキーマでは `## Exported Keys` セクションの行数が増える**ため、設定を変更していない既存ユーザーでも生成される Markdown が変わる(これまで欠落していた子テーブルが正しく現れる)。
  - **既知の残課題(今回のスコープ外、別軸のバグ)**: `FK_NAME` が NULL(`""` に正規化される)で、**同一子テーブルに複数の無名 FK 制約**が存在する場合、複合キー化後も依然として 1 つの builder にマージされ列が混ざる。今回修正した「子テーブル跨ぎのマージ」とは別軸の問題。H2 は無名制約に自動でユニーク名を割り当てるため H2 では再現困難。

### 2026-07-28 (Session 64)
- **Markdown ER 図に (A) レイアウトエンジン指定 `er-diagram-layout`、(B) テーブル別近傍 ER 図 `er-diagram-per-table`、(C) サイズ安全弁 `er-diagram-per-table-max-entities` を追加**
  - **(A) `er-diagram-layout`(既定 `elk`)**: `index.md` の Mermaid ER 図フェンス冒頭に YAML frontmatter(`---\nconfig:\n  layout: elk\n---`)を出力してレイアウトエンジンを指定する。**動機**: ER 図が横長になり線が交差して読み難く、Mermaid 公式ドキュメントが ELK を「大きく複雑な図に推奨」としているため。値は `VALID_LAYOUT_NAME_PATTERN`(`[A-Za-z0-9_-]+`)に完全一致するものだけを許可し、それ以外・空文字・null なら frontmatter 自体を省略する(不正な値で図を壊さない)。フィールドは `@Nullable String` + コンストラクタで空文字に正規化(既存の `nullToEmpty` 慣習を踏襲)。
  - **(B) `er-diagram-per-table`(既定 `true`)**: 各テーブルページ(`<outputDir>/<name>/<schema>/tables/<table>.md`)のヘッダ直後・`## Columns` の前に、そのテーブルの**近傍 ER 図**を出力する。
    - **近傍の定義**: `{T} ∪ 祖先*(T) ∪ 子孫*(T)`。**無向連結成分ではない** — 兄弟方向(「祖先の別の子孫」「子孫の別の祖先」)へは辿らない。
    - **新規実装**: `TableRef` record、`FkGraph` record(forward/backward の隣接マップ + 正準順テーブル列)、遅延初期化 `fkGraph()`、`buildFkGraph()`、`collectReachable()`、`neighborhoodOf()`。
    - **遅延初期化が必須の理由**: `nonExcludedTables()` が `protected boolean isTableExcluded(...)` を呼ぶため、コンストラクタから FK グラフを組むと ErrorProne の `ConstructorInvokesOverridable` 警告が出て「警告ゼロ」ゲートを破る。
    - **`collectReachable()` は呼び出しごとに独立した `visited` を持つ**(critical constraint)。`result`(和集合)を visited として共有すると、祖先側で訪問済みのノードから子孫探索が始まり方向が混ざる。
    - **`appendErDiagramSection(StringBuilder, List<SchemaTable>)` を抽出**し index.md 用と共有。**2 パス構造(全エンティティ → 全リレーション)を維持**する。1 パスに寄せると、後続テーブルのエンティティが先行テーブルの FK から参照されるケースで index.md の出力順が静かに変わる。
    - **子孫方向は `exportedKeys()` を使わず、全テーブルの `foreignKeys()`(imported)から逆インデックスを構築**する。理由: (1) 辺の描画元と真実の源を 1 つに保つ (2) 既存テストフィクスチャが exportedKeys を埋めていない (3) `JdbcSchemaInfoProvider.buildKeyInfo` が FK_NAME のみをキーに集約するため exported keys 側は制約名衝突で子が静かに消える潜在バグがある (4) `resolveReferencedSchema` は imported 方向を前提に書かれている。
    - クロススキーマ名の正規化は `resolveReferencedSchema` でグラフ構築時に一元化。出力順は BFS 発見順ではなく正準順序(`orderedTables()` のフィルタ)= index.md と同じ順序ルール。`er-diagram: false` が全 ER 図出力のマスタスイッチ。
  - **(C) `er-diagram-per-table-max-entities`(既定 `60`)**: 近傍のエンティティ数が上限を超えたページは、図の代わりに省略メッセージ + 全体 ER 図(`../../../index.md`)へのリンクを出力する。`0` 以下で無制限、ちょうど上限なら図を出す。**動機**: 近傍は推移閉包なのでハブテーブル経由で 200 エンティティ / 1 ページ 800KB に達しうるうえ、**GitHub の Mermaid は約 50,000 文字を超えると描画を拒否する**ため、既定 `true` のまま出荷すると既存ユーザーの図が無言で壊れる。走査の意味論(上限なしで全部辿る)は変更せず、**出力段でのみ働く退避措置**とした。
  - **配線**: 3 プラグイン(`jdbc-markdown` / `postgresql-markdown` / `mysql-markdown`)すべてで 3 設定が end-to-end で有効。3 つの generator を 8 引数コンストラクタ(telescoping)に統一し、**単一終端コンストラクタ**の形を維持した(`DEFAULT_ER_DIAGRAM_PER_TABLE_MAX_ENTITIES` を `protected static final` にして、サブクラスの 7 引数版が 8 引数版へ委譲できるようにした)。
  - **テスト**: テーブルページ ER 図・サイズ安全弁・エッジケース回帰テストを多数追加。エッジケース: 自己参照 FK(リレーションを 1 回だけ描く)/ 相互参照(循環)/ クロススキーマ FK の両方向走査 + スキーマ名の大小正規化 / 除外テーブルによる経路切断 / `products.md`(子孫のみの近傍)/ 上限の境界値 / `0`・`-1` で無制限 / 省略メッセージ内の `](../../../index.md)` リンク / `erDiagramKeysOnly` との組み合わせ。副産物として MySQL プラグインの `output()` がノーカバレッジだった穴も塞いだ。
  - **ユーザードキュメント**: `docs/USER_GUIDE.md` / `.ja.md` / `migraphe-plugin-jdbc/README.md` / `.ja.md` に 3 オプションを追記。あわせて出力ディレクトリ構成の記述誤り(per-schema `index.md` があると書かれていた)も修正。
  - **検証**: `./gradlew clean build --warning-mode all` で **ErrorProne/NullAway 警告ゼロ**、全モジュール green(1,028 テスト)、spotless 適用済み。
  - **⚠️ リリース時の注意点**:
    - **minor bump 相当**: 設定を変更していない既存ユーザーの出力が変わる(index.md に frontmatter が入り、全テーブルページに ER 図セクションが増える)。
    - frontmatter は **Mermaid 9.4+ 必須**。それ未満のレンダラーでは `---` が図の一部と解釈され構文エラーになりうる。
    - **GitHub の Mermaid は `@mermaid-js/layout-elk` を登録していないため `layout: elk` は dagre にフォールバック**する。GitHub 上ではレイアウト改善効果は得られない(図は壊れない)。
    - **既定値 60 の限界**: エンティティ数は文字数の代理指標にすぎない。1 エンティティ ≈ 45 文字 + 40 文字/カラム なので、8–10 カラムなら 60 エンティティ ≈ 22–28K 文字(安全)だが、20 カラムを超えると 50K 文字を超えうる → 値を下げるか `er-diagram-keys-only: true` を併用する。
    - **公開インターフェース `JdbcMarkdownDefinition` に抽象メソッドが 3 つ増えた**(手書き実装者はコンパイルエラー。SmallRye プロキシ利用なら影響なし)。
    - 空値/非数値の YAML は SmallRye が設定ロード時に例外を投げる(`SRCFG00040` / `SRCFG00039`)。既定値へのフォールバックはしない。**`er-diagram-layout:` を空値にするのは設定エラー**で、frontmatter を省略したい場合は許可文字集合外の文字を含む値(例 `" "`)を指定する。
  - **将来課題**:
    1. **`ErDiagramOptions` record の抽出** — コンストラクタが 8 引数に達した。公開 API の形状変更を伴うので独立したリリースサイクルで扱う。既存コンストラクタを `@Deprecated` で残し新コンストラクタへ委譲する方針案。
    2. **`JdbcSchemaInfoProvider.buildKeyInfo` の潜在バグ** — `LinkedHashMap` を FK_NAME のみでキーイングしているため、`getExportedKeys` の複数子テーブル行が制約名衝突時にマージされ `referencedTable` が上書きされる(子が静かに消える)。imported 側は 1 テーブル内で FK 名が一意なので実害なし。Exported Keys セクションの表示に影響しうる。
    3. **`JdbcMarkdownGenerator` が約 1,200 行** — 将来 `ErDiagramRenderer` の抽出を検討。
    4. サイズ上限をエンティティ数ではなく文字数ベースの判定に変える余地。

### 2026-07-23 (Session 63)
- **Markdown ER 図 / スキーマ出力のマルチスキーマ対応強化 + enum 型表示修正 + 実 PostgreSQL E2E テスト追加(コードレビュー起点)**
  - **クロススキーマ FK/exported-key リンク修正**: Foreign Keys / Exported Keys のリンクが `../tables/<t>.md`(同一スキーマ固定)で別スキーマ参照時に 404 だったのを `../../<referencedSchema>/tables/<t>.md` に修正。参照スキーマ名は `schemaInfo.schemas()` の既知名へ正規化(大小/綴り不一致対策)。
  - **ER 図エンティティ ID の単射化**: 旧 `sanitize(schema)_sanitize(table)` は連結が非単射で別スキーマ同名テーブルが衝突。`sanitize(schema)_sanitize(table)_<sha256(schema.length() + ":" + schema + table) 先頭8桁>` の純関数エンコードに変更(長さプレフィックスで単射)。表示は Mermaid エイリアス `id["table"]`(ラベル=テーブル名)。ER 図は 1 枚統合を維持し、スキーマの grouping は Mermaid `erDiagram` がサブグラフ非対応のため行わない。
  - **ER 図の細部修正**: 対象テーブル 0 件のスキーマでは空の erDiagram フェンスを出さない / リレーションラベル `fk.name()` をサニタイズし空名は `fk` にフォールバック / PK かつ FK のカラムに `PK, FK` を併記。
  - **enum/UDT 型の基底名表示**: PostgreSQL enum 列は JDBC が `"schema"."type"` + `COLUMN_SIZE=Integer.MAX_VALUE` を返すため、テーブル別 doc は `(2147483647)`、ER 図は `_schema___type_` に潰れていた。`cleanTypeName`(クォート除去 + 最後のドット以降 = 基底名)を導入し、番兵サイズ `Integer.MAX_VALUE` のときは `(...)` を付与しない。結果、実テーブル定義と同じ `user_account_status` 表示。
  - **cleanup**: `sanitizeMermaid` の正規表現を `static final Pattern` に precompile、除外判定の regex コンパイルをコンストラクタで 1 回だけにキャッシュ。
  - **実装**: すべて `migraphe-plugin-jdbc` の `JdbcMarkdownGenerator`(postgresql/mysql は継承で波及)。`/tdd-cycle` を複数サイクル(各 Red→Green→regression→tidy)。
  - **E2E**: `migraphe-plugin-postgresql` に Testcontainers PostgreSQL 16 の E2E テスト `PostgreSQLSchemaDocE2ETest` を追加。複数スキーマ + enum 列 + クロススキーマ FK + PK 兼 FK + 同名テーブルを実 DB に作り、抽出 → 生成 → 検証を通しで確認(全 Green)。
  - **検証**: clean build 成功・ErrorProne/NullAway 警告ゼロ・全モジュール green。wrs-japan で `~/.m2` の v0.4.2 jar をローカルビルドで再オーバーレイ + `migraphe pin`/`validate` OK。

### 2026-07-22 (Session 62)
- **ER 図に「PK/FK カラムのみ表示」オプションを追加 + ドキュメントの YAML キー修正 + wrs-japan での実地確認**
  - **新オプション**: `JdbcMarkdownDefinition` に `erDiagramKeysOnly`（boolean, `@WithDefault false`、YAML キー `er-diagram-keys-only`）を追加。`true` で ER 図の各エンティティを主キー・外部キーのカラムのみに絞る（リレーションは不変）。デフォルト `false` は全カラム表示。jdbc/postgresql/mysql の各 generator を 5 引数コンストラクタ化（3/4 引数は委譲オーバーロードで温存）し、各 plugin で `definition.erDiagramKeysOnly()` を配線。テスト 2 本追加（keys-only で非キー列が消える / デフォルト全カラム維持）。全モジュール green、clean build + ErrorProne/NullAway クリーン。
  - **ドキュメント修正**: USER_GUIDE(en/ja) が ER 図オプションの YAML キーを camelCase（`erDiagram`）で記載していたが、SmallRye `@ConfigMapping` は kebab-case（`output-dir` と同じ規約）のため `erDiagram: false` は認識されず無視される既存バグを修正。正しくは `er-diagram` / `er-diagram-keys-only`。
  - **wrs-japan での実地確認**: ローカルビルドの `migraphe-plugin-jdbc` / `migraphe-plugin-postgresql` jar を `~/.m2` の JitPack キャッシュ（`com.github.kakusuke.migraphe:...:v0.4.2`）に上書きし、`migraphe.lock.yaml` を `migraphe pin` で再ピン。実 DB で `migraphe generate` が ER 図付き Markdown を生成することを確認（デフォルト全カラム、スキーマ修飾型 `"app"."language_code"` のサニタイズも実証）。
  - **補足**: Session 61 の一部編集（識別子サニタイズ = Step 5、および PostgreSQL/MySQL 配線 = Step 7）がツール出力障害でディスクに未反映だったことを clean build で検出し、直接編集で再実装・grep 永続化確認・再検証した。

### 2026-07-22 (Session 61)
- **DB スキーマ出力 generator に ER 図（Mermaid）出力を追加（3方言すべて）**
  - **概要**: Markdown 系アウトプットプラグイン（`jdbc-markdown` / `postgresql-markdown` / `mysql-markdown`）が、DB 全体で 1 枚の ER 図を Mermaid 記法（```mermaid `erDiagram`）で `index.md` に埋め込むようにした。SVG ファイルは生成しない。
  - **仕様**: エンティティ = 各テーブル（カラム行に型・PK/FK 印。PK かつ FK のカラムは Mermaid の制約により PK 優先表示）。ビューは対象外。リレーション = 外部キー（imported）から `参照先 ||--o{ FK保持テーブル : "FK名"`。カーディナリティは現状一律 1 対多（`||--o{`）固定。参照先テーブルが出力対象に存在しない（exclude 等）FK はリレーションを描かない（空エンティティ防止）。テーブル名・カラム名・型名は Mermaid 安全な識別子にサニタイズ（非英数字を `_` に置換。例 `character varying(255)` → `character_varying_255_`）。単一スキーマ前提の割り切り。
  - **新オプション**: generator 定義（`JdbcMarkdownDefinition`）に `erDiagram`（boolean, `@WithDefault true`）を追加。`erDiagram: false` で ER 図セクションを抑制できる。
  - **実装（`/tdd-cycle` を 7 サイクル）**: erDiagram フラグ → エンティティ生成 → FK/リレーション → 参照先スキップ → 識別子サニタイズ → `false` 配線 → PostgreSQL/MySQL への波及。`JdbcMarkdownGenerator.appendErDiagram`（+ サニタイズ/参照先ガード）、`JdbcMarkdownDefinition.erDiagram()`、jdbc/postgresql/mysql 各 plugin で `definition.erDiagram()` を配線、各 generator に 4 引数コンストラクタを追加。
  - **検証**: 全モジュール green、spotless clean。
  - **将来課題**: カーディナリティ精緻化（NULL 許容 / 複合キー）、複数スキーマの厳密対応。

### 2026-06-26 (Session 60)
- **Maven Central 登録に向けた全モジュール Javadoc 整備（英語・javadoc 警告ゼロ化）**
  - **Motivation**: Maven Central は javadoc jar / sources jar を必須要求し、公開 API はプラグイン開発者が直接参照する。調査の結果、204 main ソースファイル中 Javadoc があるのは 72（35%）のみで、特に public API（`migraphe-api`）のコア SPI 9 インターフェースが完全に未文書化、PostgreSQL/MySQL プラグインは約 5% しか整備されていなかった。
  - **基盤整備（`build.gradle.kts`）**: `subprojects` の `java {}` に `withJavadocJar()` / `withSourcesJar()` を追加（全 8 モジュールで `*-javadoc.jar` / `*-sources.jar` を生成）。`tasks.withType<Javadoc>` に `Xdoclint:all`（`-quiet`）+ UTF-8 を設定し、Javadoc 警告をドキュメント品質ゲートとして可視化（`Werror=false` のためビルドは落とさない）。
  - **整備内容**: 全 204 ファイルの型（class/interface/record/enum）と public/protected メンバ（メソッド・コンストラクタ・record コンポーネント `@param`・enum 定数）に英語 Javadoc を付与。既存の日本語 Javadoc / インラインコメントも英語へ書き換え（`Result` の `value()`/`error()`、`ExecutionRecord` のコンポーネントコメント等を含め main java から日本語を一掃 = 残存 0）。SPI 型は ServiceLoader 発見と `META-INF/services` リソースを明記、実装者・呼び出し側双方の契約を記述。実装に合わせた正確な記述を徹底（例: `EnvironmentFactory.createEnvironment` の `@throws` を実体の `PluginNotFoundException` に修正）。
  - **オーケストレーション**: Explore でカバレッジマップを作成後、`migraphe-api` を 2 エージェントで先行整備して英語スタイル基準を確立（warning ゼロを先に達成）。共通スタイルガイドを scratchpad に書き出し、残りを「編集専任エージェント（gradle 非実行）」17 並列でパッケージ単位に分担 → ルートビルドロック競合を避けるため javadoc 検証は親が一括・逐次で実施。
  - **警告ゼロ化（クリーンアップ）**: 中央検証で検出した全件を修正 — 別パッケージへの未解決 `{@link Main}` を FQN 化（参照エラー）、`{@code ...&#42;&#42;/*.yaml}` の EscapedEntity を `<code>` 要素化（コメント終端 `*/` 回避とエンティティ解釈を両立）、暗黙 public デフォルトコンストラクタ約 40 件をクラスの実体に応じて修正（静的ユーティリティ＝private ctor、被インスタンス化型・Builder・ServiceLoader provider＝public ctor + Javadoc、抽象型＝protected）。
  - **回帰修正**: `MigrapheExtension`（Gradle managed type）のコンストラクタを誤って `protected` 化し ObjectFactory が生成不能になり TestKit 13 件が失敗 → `public` に戻して解消（Gradle は extension に public 引数なしコンストラクタを要求）。
  - **検証**: `./gradlew clean build` green、`javadoc --rerun-tasks` の警告/エラー **0**、テスト失敗 0、ErrorProne/NullAway clean、main java の日本語残存 0、全 8 モジュールで javadoc/sources jar 生成を確認。
  - **未了（Maven Central 残作業）**: POM メタデータ（name/description/url/licenses/developers/scm）と GPG 署名・OSSRH/Central Portal 連携は本セッション範囲外。

### 2026-06-25 (Session 59)
- **CLI 経路で `${VAR}` の env/sysprop 展開が効かないバグを修正（OS環境変数を `${env.VAR}` に名前空間化）**
  - **Motivation**: ユーザー報告。`password: ${PROBE_PW}` のような設定が、環境変数 `PROBE_PW` をプロセスに渡していても全て `SRCFG00011 Could not expand` で失敗していた。`${VAR:default}` だけは常に default に解決される（式評価のインラインフォールバックで ConfigSource を引かないため）という症状も一致。原因は `ConfigLoader.loadConfig` が `new SmallRyeConfigBuilder().addDefaultInterceptors()` のみを呼び、**env/sysprop の ConfigSource を一切登録していなかった**こと（式評価インターセプタはあるが展開先が無い）。コア（variables マップ ordinal 600）や `--env` プロファイルとは独立した、`ConfigLoader` の組み立ての問題だった。
  - **設計判断**: 単純な `addDefaultSources()` 追加では SmallRye の `EnvConfigSource` が環境変数名を正規化して（`TARGET_FOO` → `target.foo`）フラットな設定キー空間に直接乗せるため、`ConfigLoader.extractTargetIds`（`getPropertyNames()` を列挙して `target.` 接頭辞からターゲットIDを抽出）に `TARGET_*` 環境変数が混入するリスクがある。これを避けるため、**OS環境変数を `env.` 接頭辞に隔離**する方式を採用（ユーザー提案）。systemProperty は migraphe を起動する側が `-D` で明示的に渡す信頼入力なので `environments`/`variables` と同列に生キーのまま残す。
  - **最終的な解決順位（ordinal）**: `variables`(600, Gradle注入) > `environments/*.yaml`(500) > sysprop(400, `${VAR}`) > OS env(300, `${env.VAR}` のみ) > multi-file YAML(100)。
  - **実装（`/tdd-cycle` を 4 サイクル）**:
    1. （暫定）`addDefaultSources()` 追加 + sysprop 生キー解決のリグレッションテスト `shouldExpandSystemPropertyInYamlValue`。
    2. `System.getenv()` を `env.<NAME>` キーに詰めた `MapConfigSource(envVars, 300)` を登録 → `${env.VAR}` 解決（`shouldExpandEnvVarWithEnvPrefix`）。`MapConfigSource` に ordinal 指定コンストラクタを追加。
    3. 生キー `${VAR}` が env から解決されない（隔離）テスト `shouldNotExpandEnvVarWithBareKey`。
    4. `addDefaultSources()` を除去し、sysprop は `System.getProperties()` を `MapConfigSource(sysProps, 400)` として明示登録（`SysPropConfigSource` は依存に無かったため）。これで env 隔離と sysprop 生キー解決が両立。
  - **ドキュメント**: `docs/USER_GUIDE.md`/`.ja.md`（環境ファイル例・本番環境例・変数置換の総括記述に `${env.VAR}` 必須を明記）、`docs/ARCHITECTURE.md`（設計判断5を解決順位＋env隔離の根拠付きで詳述）、`sample/{cli,gradle}/targets/{pg,mysql}.yaml`（`${env.POSTGRES_PASSWORD:...}` / `${env.MYSQL_PASSWORD:...}` に修正）。
  - **既知の影響（破壊的変更ではないが利用側で要注意）**: env の参照構文が `${VAR}` → `${env.VAR}` に変わった（従来 CLI では env 展開自体が動いていなかったため実害は限定的）。
  - **検証**: `ConfigLoaderTest` 17件 green、`mcp__migraphe-build__run_errorprone_check`（全モジュール `clean build --warning-mode all`）exit 0。

### 2026-06-25 (Session 58)
- **環境プロファイル選択 `--env <name>` を CLI に実装（up/down/status）**
  - **Motivation**: `environments/<name>.yaml` のオーバーレイ機構はコア層（`ConfigLoader.loadConfig(baseDir, envName, variables)`）に実装済み・テスト済みだったが、CLI から環境を選択する経路が無く、`ExecutionContext.load` が常に envName=null で呼ばれていたため一切適用されなかった。`docs/USER_GUIDE.md` は `migraphe up --env production` と記載していたが実際には動かないドキュメント/実装ギャップ状態だった。
  - **実装（`/tdd-cycle` を 4 サイクル）**:
    1. `ExecutionContext.load(Path, PluginRegistry, @Nullable String envName)` および `(..., envName, Map variables)` オーバーロードを追加。内部で `configLoader.load(...)` → `configLoader.loadConfig(baseDir, envName, variables)` に切替。既存2オーバーロードは envName=null 委譲で後方互換維持。
    2. `Main.parseEnvOption(String[])`（package-private）追加。tidy で `parseNameOption` と共通化し `parseValueOption(args, flag)` を抽出。
    3. `Main.loadContext(baseDir, pluginRegistry, args)` を抽出し、`Main.run` の up/down/status 経路を `ExecutionContext.load(baseDir, pluginRegistry, parseEnvOption(args))` 配線に変更。
    4. **位置引数バグ修正**: `createUpCommand` / `createDownCommand` が `--env <value>` を位置引数（マイグレーションID/version）として誤取得していた。`firstPositionalArg(String[])` を追加し、コマンド語・値付きフラグ（`--env`/`--name`）とその値・真偽フラグ（`-y`/`--dry-run`/`--all`）を読み飛ばして最初の位置引数を返すよう修正。printUsage に `--env <name>` を追記。
  - **挙動**: `environments/<name>.yaml` が存在しなければフラグは無視（ベース設定）。`validate`/`generate` は独自ロード経路のため未対応（フォローアップ）。Gradle plugin も別途。
  - **検証**: `./gradlew build`（全モジュール、テスト + spotless + ErrorProne）成功。新規テスト: `ExecutionContextTest`（envName で target 上書きが反映）、`MainTest`（parseEnvOption / loadContext 配線 / firstPositionalArg のフラグ読み飛ばし）。

### 2026-06-25 (Session 57)
- **ドキュメント整理: プラグインの使い方を各プラグイン README に集約し、USER_GUIDE はリンク誘導に集約**
  - **方針（ユーザー合意済）**: (1) プラグインの使い方はプラグイン側 README に集約。(2) メインドキュメント（USER_GUIDE）はプラグイン一覧テーブル＋リンク＋1行説明にとどめる。(3) 各プラグイン README はそのプラグインのオプションを**すべて**列挙・説明することを必須とする。(4) 英語版・日本語版の両方を同期。
  - **各プラグイン README（英・日 計8ファイル）にオプション全列挙**: `migraphe-plugin-jdbc` / `-postgresql` / `-mysql` / `-generator-json`。**ターゲットフィールド**表（既存を補完）、**タスクフィールド**表（`name`/`description`/`target`/`dependencies`/`up`/`down`/`autocommit` を新設。`SqlTaskDefinition` 由来）、**ジェネレーターフィールド**表（`name`/`type`/`source.type`/`source.target`/`output-dir`（default `docs/schema`）/`excludes[].schema`/`excludes[].table`。`JdbcMarkdownDefinition` 由来）を新設。
  - **方言依存の挙動を各 README へ移設**: 複数文分割（PostgreSQL のドル引用符 `$$`、MySQL の再帰 `BEGIN ... END` / `DELIMITER`、汎用 JDBC の標準 `;` 分割）と Autocommit のユースケースを、USER_GUIDE から具体例ごと各プラグイン README へ移した。jdbc README には jdbc-markdown の出力構造と imported/exported 外部キーの説明も移設。
  - **`password` の必須/任意の食い違いを解消**: postgresql/mysql README が `password` を「必須」と記載していたが、コード（`PostgreSQLEnvironmentDefinition` / `MySQLEnvironmentDefinition`）は `Optional<String>`。実装に合わせて全プラグインで「任意」に統一。
  - **USER_GUIDE.md / .ja.md の整理**: ターゲットのDB別設定例・複数文分割の方言別例・ストアドプロシージャ例・Autocommit のDB固有ユースケース・generator のタイプ別フィールド詳細を削除し、概要＋プラグイン一覧テーブル（リンク+1行説明）＋各 README への誘導に置換。`generate` コマンド／source-output アーキテクチャ／プラグイン一覧などの共通基盤は維持。
  - **検証**: 外部相対リンク（`../migraphe-plugin-*/README*.md`）の解決、各 README 内アンカー（`#target-fields` / `#task-fields` / `#generator-fields` / `#autocommit-mode` および日本語版アンカー）と見出しの一致、英/日の見出し数一致、TOC に削除セクションへの dead anchor が無いことを確認。コード変更なし（ドキュメントのみ）。

### 2026-06-01 (Session 56)
- **Gradle 8.5 → 9.5.1 へアップグレード（Dependabot PR #15 の CI 失敗を解消）**
  - **JUnit Platform launcher**: Gradle 9 はテスト実行時クラスパスに JUnit Platform launcher を暗黙追加しなくなったため、`migraphe-api` などで `Failed to load JUnit Platform` で失敗していた。ルート `build.gradle.kts` の `subprojects { dependencies { ... } }` に `testRuntimeOnly(libs.junit.platform.launcher)` を一元追加し、`migraphe-core` / `migraphe-gradle-plugin` に残っていた個別宣言を削除して重複を解消。
  - **NullAway（Gradle 9 が API に null 注釈を追加）**: `MigrapheGenerateTask` で `Property.getOrElse(null)` → `getOrNull()`、`new GradleException(e.getMessage(), e)` → `String.valueOf(e.getMessage())` に修正。
  - **タスク検証の厳格化（警告 → エラー）**: Gradle 9 は入力プロパティの正規化戦略とタスクのキャッシュ可否注釈を必須化。`AbstractMigrapheTask` の `getBaseDir()` に `@PathSensitive(RELATIVE)`、`getPluginClasspath()` を `@InputFiles` → `@Classpath` に変更。`@DisableCachingByDefault` は継承されないため、5 つの具象タスク（Up/Down/Status/Validate/Generate）すべてに付与。
  - **mise**: `.mise.toml` から `gradle` 行を削除し、gradle バージョンの source of truth を Gradle Wrapper（`gradle-wrapper.properties`）に一本化した（CI/IDE/Dependabot はすべて wrapper 経由で動作するため。mise は `java` の管理に専念）。
  - **検証**: `./gradlew build`（全 956 テスト + spotless + ErrorProne）成功。CI ワークフロー（`gradle/actions/setup-gradle@v6`）は変更不要。Gradle 10 向けの前方互換 deprecation 警告は残るが 9.5.1 ビルドには影響しないためスコープ外。

### 2026-06-01 (Session 55)
- **SQL 文分割をパーサーコンビネーター方式に刷新し、方言ごとの文法を各プラグインで独自定義**
  - **Motivation**: 2 件の実害を解消するため。(1) MySQL で複数 SQL 文をデフォルト（トランザクション）モードで書くと、従来は 1 回の `Statement.execute()` にまとめて渡していたため失敗していた。(2) PostgreSQL の `DO $$ ... $$ LANGUAGE plpgsql` が autocommit モードの素朴な正規表現分割で `$$` 内の `;` により壊れていた。素朴な正規表現/文字列スキャン方式では方言ごとの字句（ドル引用符・バッククォート・`BEGIN...END` ブロック・DELIMITER）を正しく扱えないため、文法を宣言的に組めるパーサーコンビネーターへ刷新した。
  - **設計（パーサーコンビネーター）**: `migraphe-plugin-jdbc` に汎用ツールキット `io.github.kakusuke.migraphe.jdbc.statement` を新設。`SqlParser` インターフェースと `SqlParsers` のコンビネーター群（`literal`/`seq`/`or`/`anyChar`/`not`/`many`/`opt`/`keyword`/`ref`/`quoted`/`lineComment`/`delimited`/`standardRegion`/`whitespace`）で文法を宣言的に合成する。`StatementSplitter` が分割エンジン、`DelimiterDirective` が DELIMITER フックを表す。
  - **責務分担（JDBC は汎用のみ・方言は各プラグイン）**: `StatementSplitter.standard()` は文字列リテラル/識別子/`--`/`/* */` コメント内の `;` を分割せず、各セグメントを生のまま（外側 trim のみ）保持する。多文字区切り＋ DELIMITER ディレクティブフックに対応。方言固有の文法は各プラグインで独自定義する。
  - **精緻化（先頭トリビア strip の廃止）**: 当初は各セグメント先頭のトリビア（空白・コメント）を strip していたが、これを廃止。実機検証（コメントのみ／`/*!*/` 実行コメント／`/*+*/` ヒントは MySQL/PostgreSQL/H2 でエラーにならず、空白のみのみが `Query was empty`、しかも `trim()` で除外される）に基づき、先頭コメントを次の文に付随させて保持する方式へ変更した。`StatementSplitter` から `trivia` 引数を撤廃しコンストラクタを `(region, char)` / `(region, String, DelimiterDirective)` の 2 つに整理、DELIMITER 検出は先頭空白のみスキップした probe 位置で行う。これにより MySQL の `/*!...*/` 実行コメントやオプティマイザヒントが文として保持され、`--` 行コメントの改行も文内部に残る。
    - **PostgreSQL**: `PostgreSqlGrammar`（ドル引用符 `$tag$...$tag$`）。`DO $$...$$` / `CREATE FUNCTION ... $$...$$` を 1 文化し、内部 `;` で割れない。**キーワードブロックは持たない**ので `BEGIN;`/`COMMIT;` のトランザクション制御文は独立分割される（`BEGIN` をブロック開始として誤飲しない）。`PostgreSQLEnvironment.statementSplitter()` でオーバーライド。
    - **MySQL**: `MySqlGrammar`（バッククォート識別子、`#` および `-- `（空白要求）コメント、`\'`/`''` エスケープ文字列、**再帰ブロック文法** BEGIN/IF/CASE/LOOP/WHILE/REPEAT、**DELIMITER** ディレクティブ）。再帰文法によりブロック内 `;` を非分割とする挙動が自然に導かれる。`MySQLEnvironment.statementSplitter()` でオーバーライド。
  - **配線（両モードで分割ループ統一・旧 SqlStatements 削除）**: `JdbcEnvironment.statementSplitter()` を追加（既定は `StatementSplitter.standard()`）。`JdbcUpTask`/`JdbcDownTask` は autocommit/transaction **両モードとも** `environment.statementSplitter().split()` でループ実行する（transaction モードは最後に 1 回だけ commit）。旧 `SqlStatements` は削除。
  - **テスト**: 各方言文法のユニットテスト（`SqlParsersTest`/`StatementSplitterTest`/`PostgreSqlGrammarTest`/`MySqlGrammarTest`）、Testcontainers 結合テスト（`MySQLIntegrationTest`/`PostgreSQLIntegrationTest`）、CLI e2e（`UpCommandTest` に PostgreSQL の DO/複数文/FUNCTION、新規 `UpCommandMySQLTest` に MySQL の複数 CREATE TABLE/PROCEDURE/DELIMITER）。`migraphe-cli/build.gradle.kts` のテスト依存に `testImplementation(project(":migraphe-plugin-mysql"))` と testcontainers-mysql を追加（テストスコープのみ）。
  - **TDD 段取り**: micro-plan → test-writer → minimal-fix → regression-guard → tidy の `/tdd-cycle` を複数ループで進行（コンビネーター基盤 → StatementSplitter.standard → PostgreSQL ドル引用符 → MySQL 再帰ブロック/DELIMITER → JdbcUp/DownTask 配線 → 結合・CLI e2e）。

### 2026-05-29 (Session 54)
- **3 つの Executor (`MigrationExecutor` / `ParallelMigrationExecutor` / `RollbackExecutor`) を `DagExecutor` 1 つに統合**
  - **Motivation**: Session 53 の fail-soft 化で 3 つの同型ロジックを同期更新する保守税が顕在化。今後の observability / retry / hooks 追加で 3 倍コストが乗るため一本化。本質的に 3 つとも「DAG を direction + maxParallelism + ready-queue で消化する worklist」であり同一アルゴリズムの specialization。
  - **新クラス**: `DagExecutor(MigrationGraph graph, HistoryRepository history, ExecutionListener listener, ExecutionDirection direction, int maxParallelism)` (`migraphe-core/.../execution/DagExecutor.java`, ~340 行)。`Executor` interface を実装し `determineTargetNodes` / `execute` の他 DOWN 専用の `determineRollbackTargets` を提供。
  - **vthread 統一**: `maxParallelism=1` でも vthread + Semaphore(1) + `PriorityBlockingQueue` + `ReadyNodeTracker` パスを通す。`Thread.startVirtualThread` の overhead は ~50μs/task で典型 migration の 0.05% 未満 (ユーザー合意済の許容コスト)。
  - **direction 切替の集約点**: `taskFor(node)` (upTask/downTask)、`transitiveSuccessorsOf(id)` (getAllDependents/getAllDependencies)、`createPlanFor(set)` (createExecutionPlanFor/createReverseExecutionPlanFor)、`recordSuccess` (upSuccess/downSuccess)、`isAlreadyInRequiredState` (UP: 既実行スキップ "already executed" / DOWN: 未実行スキップ "not executed") の 5 ヘルパーに集約。
  - **`ReadyNodeTracker` を direction-aware に拡張**: 3 引数コンストラクタ `(graph, targetNodes, direction)` を新設し、UP では既存通り `getDependencies`/`getDependents`、DOWN では逆転 — `getDependents`/`getDependencies` を使う `predecessors` / `successors` 2 つの private helper にロジックを集約。
  - **Sync ラッパー常時化**: `DagExecutor` のコンストラクタが内部で `SynchronizedHistoryRepository` / `SynchronizedExecutionListener` を `instanceof` チェック付きで自動装着 (二重ラップ回避)。consumer 側 (`UpCommand` / `MigrapheUpTask`) で if-分岐 + 手動 wrap が消えた。
  - **consumer 4 ファイル差し替え** (`migraphe-cli` / `migraphe-gradle-plugin`): UP 系は `int maxParallelism = execConfig.parallel() ? execConfig.maxParallelism() : 1; return new DagExecutor(..., ExecutionDirection.UP, maxParallelism);` の 2 行に縮退。DOWN 系は `new DagExecutor(..., ExecutionDirection.DOWN, 1)` で構築し `determineRollbackTargets` を直接呼ぶ。合計 +24/-32 行。
  - **削除**: `MigrationExecutor.java` / `ParallelMigrationExecutor.java` / `RollbackExecutor.java` の本体 3 + 対応する旧テスト 3 = 6 ファイル削除。
  - **テスト**: 旧 3 テストファイル (1,394 行) を `DagExecutorSequentialUpTest` (10 件) / `DagExecutorParallelUpTest` (12 件) / `DagExecutorRollbackTest` (10 件) へリネーム + 移植、`MockExecutionListener` を `core/execution/support/MockExecutionListener.java` に共通化 (6 重複 → 1)。`ReadyNodeTrackerTest` に DOWN initial-ready / DOWN markCompleted 2 件を追加。全 1,400+ テスト 100% 緑。
  - **副産物**: DOWN parallel が自然にサポート対象 (現状は `execution.parallel` は UP-only のセマンティクスを維持、設定 expose は将来課題)。
  - **TDD 段取り**: micro-plan → test-writer → minimal-fix → regression-guard → tidy の `/tdd-cycle` を 7+ ループで進行 (ReadyNodeTracker direction / DagExecutor 骨格 / UP happy path / parallel UP / DOWN rollback / determineRollbackTargets / 共通化 / 残テスト一括移植)。
  - **Branch 戦略**: `origin/main` から `refactor/dag-executor-unification` を切って作業。

### 2026-05-28 (Session 53)
- **Executor を fail-fast から fail-soft へ統一: 失敗時も独立タスクは完走させて rerun の冪等性を保つ**
  - **Motivation**: ユーザーから「up / down を並列に実行し、どれかが止まると `failureDetected` で dispatch 即停止 → in-flight は完走するが queue 上のノードはドロップ → rerun したときに『最初から成功実行した場合に流れたはずのタスク』とは違う tasks が流れる ⇒ idempotency が壊れている」という指摘。原因は 3 executor の fail-fast 設計に共通する idempotency hole。
  - **採用したセマンティクス (fail-soft / `make -k` 相当)**: 失敗ノードはその場で failure record を残しつつ、**失敗ノードに (推移的に) 依存しないタスクは引き続き実行**。失敗ノードの依存ツリーに属するタスクは `onNodeSkipped` で reason=`"dependency failed: <id>"` 通知 + skippedCount に加算。すべての実行可能タスクが終了したのち、failure が 1 件でもあれば全体結果は `failure`。
  - **適用範囲**: ParallelMigrationExecutor (並列 UP) / MigrationExecutor (直列 UP) / RollbackExecutor (直列 DOWN) の 3 つ全て。デフォルト挙動として実装、config フラグや CLI フラグでの切り替えは設けない (ユーザー合意)。
  - **実装ポイント**:
    - **直列 UP / DOWN**: `Set<NodeId> failedNodes` を loop scope で持ち、各ノード処理前に `findFailedDependency` / `findFailedDownDependency` で依存先 (UP は `graph.getDependencies`, DOWN は `graph.getDependents`) が `failedNodes` に含まれていないかチェック。該当すれば skip 通知 + `failedNodes` 追加 + `continue`。失敗パスから `return` を削除し、ループ完了後に `failedNodes.isEmpty()` で結果分岐。トポロジカル順序で逐次処理するため、推移伝播は自動成立 (親が failedNodes に入れば子も自動的に検知)。
    - **並列 UP**: `failureDetected.get() → drop` 短絡を削除。代わりに `Set<NodeId> failedNodes = ConcurrentHashMap.newKeySet()` を導入し、失敗 vthread の中で `graph.getAllDependents(failedId)` で推移的子集合を計算 → 各子について `failedNodes.add()` CAS で勝った場合のみ skip 通知 + `latch.countDown()`。失敗ノードは `processCompletion(tracker.markCompleted)` を呼ばない (= 子の inDegree は 0 にならず readyQueue に投入されない) ことで、失敗ノードの子が dispatch されないことを保証。
    - **並列ループ**: `for (i = 0..totalNodes) readyQueue.take()` を `while (latch.getCount() > 0) readyQueue.poll(100ms)` に書き換え。失敗伝播で latch を直接減算するため、メインループは失敗ノードの子を queue から待つ必要がない (poll の null は無視して次回)。Race 保険として dispatch 直前に `failedNodes.contains(node.id())` をチェックして二重処理を防ぐ。
    - **`skippedCount` を AtomicInteger 化** (並列のみ): 失敗伝播は vthread 内で発生するため thread-safe な加算が必要。
  - **`ReadyNodeTracker` は変更不要**: 失敗ノードを `markCompleted` しない方針なので、子の inDegree が 0 にならず自動的に dispatch されない仕組み。トラッカー API は触らずに済んだ。
  - **テスト**: 7 TDD cycle で進行。
    - 直列 UP: `shouldContinueExecutingIndependentNodesAfterFailure` (A 失敗時に独立な B が完走), `shouldSkipTransitiveDependentsWithReasonOnFailure` (A→B→C で A 失敗時に B, C が `"dependency failed: a"` / `"dependency failed: b"` で skip)
    - 並列 UP: `shouldSkipDependentsOnFailure` (旧 `shouldNotExecuteDependentsOnFailure` を fail-soft 化), `shouldContinueIndependentNodesAfterFailure`, `shouldSkipAllDependentsOnFailure` (A→B, A→C で兄弟独立な B, C 両方 skip), `shouldSkipMultiDepNodeIfAnyParentFails` (A→C, B→C で A 失敗 + B 成功 → C は A 失敗のため skip)
    - DOWN: `shouldContinueIndependentNodesAfterDownFailure`, `shouldSkipUpstreamOnDownFailure` (DOWN 方向で B 失敗時に「B の DOWN を待っていた」UP 親 A が skip)
    - `MockExecutionListener` 3 ファイルとも `Map<NodeId, String> skipReasons` を追加して reason を assert できるように。
  - **既存テストの handling**: `shouldNotExecuteDependentsOnFailure` は名前と意図を `shouldSkipDependentsOnFailure` に更新し、`listener.skippedNodes` + `skipReasons` の追加 assert を入れた。「dependent は実行されない」という不変条件は変わらないため、回帰は出なかった。
  - **ドキュメント更新**: `docs/USER_GUIDE.{md,ja.md}` の並列実行セクションの "fail-fast" 記述を fail-soft + 冪等性の説明に置換。`CLAUDE.md` の Design Decision 13 (Parallel Execution) も "Fail-fast" → "Fail-soft (revised Session 53)" に更新。
  - **アウトオブスコープ**: failed node の **ロールバック** (例: 失敗時に in-flight の成功分を auto-revert する) は対象外。ユーザーは引き続き手動 down or 修正 + rerun で対処。冪等性が保たれていれば rerun で過剰実行は起きない。
  - **Sample E2E**: 計画中だがメイン spec 確認は unit test で済んだため未実施。実機 DB で意図的失敗を仕込んでの確認は次セッションでも可。
  - Tests: 全モジュール 100% passing (`./gradlew test` で全 task UP-TO-DATE / spotless / ErrorProne クリーン)。`migraphe-plugin-mysql:test` の Testcontainers 並列起動干渉と思われる flake は単独再実行で解消。7 micro TDD cycle で進めた。

### 2026-05-28 (Session 52)
- **`project.scan-root`: tasks/targets/environments/plugins の親ディレクトリを `migraphe.yaml` 直下から切り離せるように**
  - **Motivation**: ユーザーから「`migraphe.yaml` 本体は repo ルートに置きつつ、`tasks/`, `targets/`, `environments/`, `plugins/` をサブディレクトリにまとめたい」という要望。これまでは `migraphe.yaml` の親 (`baseDir`) 直下に全部置く前提だった。
  - **設計**: `migraphe.yaml` の `project.scan-root` (Optional<String>) を 1 つ追加すれば、その値が tasks/targets/environments/plugins の探索起点を一括で切り替える。値は `migraphe.yaml` の親ディレクトリ起点の相対パス、もしくは絶対パス。未指定なら従来通り `baseDir` と同じ (= 完全な後方互換)。**命名は TypeScript の `rootDir` 由来ではなく Liquibase の `searchPath` 系の "scan の起点" を直接表現する `scan-root` を採用** — ユーザーが `config-dir` / `root-dir` 両案にしっくり来ず、Liquibase / Flyway / Cargo の慣習を見直した上で再選択した経緯あり。
  - **CLI と Gradle で挙動を完全一致させる**: 両方とも同じ `migraphe.yaml` フィールド経由でのみ指定 (Gradle DSL に新規プロパティは追加しない)。`MigrapheExtension.baseDir` は引き続き `migraphe.yaml` の親、`ConfigLoader` 内部で `scan-root` を解決する。
  - **実装**:
    - `ProjectConfig.ProjectSection.scanRoot()` (Optional<String>) を追加
    - `ConfigLoader.resolveScanRoot(baseDir, projectConfigFile)` を private helper として導入し、`loadConfig` 内で `scanRoot` を解決。targets/tasks/environments の `YamlFileScanner` 呼出 + `TaskIdGenerator.generateTaskId` の baseDir を全て scanRoot に統一
    - `ConfigLoader.resolveScanRoot(baseDir)` を public ラッパーとして公開 (Gradle plugin / `ExecutionContext` で再利用するため)
    - `ExecutionContext` record に `Path scanRoot` を追加し、`load()` factory で計算
    - `PluginConfigPreParser` (SnakeYAML 直読み) でも `project.scan-root` を pre-parse し、`PluginConfigParseResult.scanRoot()` で取り出せるように
    - CLI `Main.resolvePluginsDir(baseDir, parsed)` を新設し、`initializePluginRegistry` と `GenerateCommand` の plugins ディレクトリ参照を `scanRoot.resolve("plugins")` に統一
    - Gradle plugin `MigrapheGenerateTask` の `context.baseDir().resolve("plugins")` を `context.scanRoot().resolve("plugins")` に差し替え
  - **`migraphe.yaml` の二重 parse は許容**: scan-root を取り出すために `ConfigLoader.loadConfig` 内で projectConfig 限定の SmallRyeConfig を組む。`ExecutionContext.load` でも `resolveScanRoot` を再度呼ぶ。性能影響軽微で、`scan-root` キーに `${VAR}` を含める用途は想定しない (= 変数展開なしで取り出す現方式で十分)。
  - **適用対象外**: `migraphe.yaml` 本体, `migraphe.lock.yaml`, `plugins:` / `repositories:` セクション (これらは `migraphe.yaml` 内のキーなので scan-root の影響を受けない)。`generators` の `outputDir` も現状 baseDir 相対のままで scope out (将来必要なら別途設計)。
  - **テスト**: `ConfigLoaderTest` に 4 件 (scanRoot 未指定 / `scan-root: subdir` の targets / tasks / environments / 絶対パス)、`PluginConfigPreParserTest` に 1 件、`MainTest` に 2 件 (Optional あり/なし)、`ExecutionContextTest` に 1 件 (`shouldResolveScanRootFromProjectConfig`)、`MigrapheValidateTaskFunctionalTest` に 1 件 (Gradle TestKit + scan-root レイアウト) を追加。`MigrapheGenerateTaskFunctionalTest` で `subdir/plugins/` 経由でプラグインを発見できるかを直接検証する案は、Jackson 等の transitive 依存を手動コピーする必要があり TestKit では現実的でないため断念 → 代わりに `ExecutionContext.scanRoot()` の core unit test で保証する形に整理した。
  - **`PluginConfigParseResult` のシグネチャ変更**: record に第 3 コンポーネント `Optional<String> scanRoot` を追加し、既存テスト 6 箇所のコンストラクタ呼出を `, Optional.empty()` 追記で更新。compact constructor で null guard あり。
  - **E2E で発見した bug 2 件 (修正済み)**:
    - `ConfigValidator.validate(baseDir)` が `scanner.scanTargetFiles(baseDir)` / `scanner.scanTaskFiles(baseDir)` をハードコードしていたため、`migraphe validate` (CLI) / `migrapheValidate` (Gradle) で `scan-root` 配下の tasks/targets を 0 件と認識していた。`new ConfigLoader().resolveScanRoot(baseDir)` で解決した scanRoot を渡すよう修正。`ConfigValidatorTest.shouldValidateUsingScanRootForTargetsAndTasks` で回帰ガード。
    - CLI の `ValidateCommand.displayCheckResults` で「Checking targets (X files)」の件数表示が `scanner.scanTargetFiles(baseDir)` を使っており、ConfigValidator が修正されても表示だけが 0 のままだった。同じく scanRoot 経由に修正。
  - **Sample プロジェクトでの E2E 確認 (実施済み)**: `sample/cli` と `sample/gradle` を `/tmp` にコピーして `scan-root: config` レイアウトに移行し、`migraphe validate` と `./gradlew migrapheValidate` 両方で `targets 2 / tasks 19 / Validation successful.` を確認。Sample 本体は無変更。
  - Tests: 全モジュール 100% passing. `./gradlew clean build --warning-mode all` で警告ゼロ、Spotless / ErrorProne クリーン。10+ micro TDD cycles で進めた。

### 2026-05-25 (Session 51)
- **リリースアーカイブをフラット化 (PR #29) + バージョン 0.3.0 への bump + リリース手順の明文化**
  - **Archive flatten**: `migraphe-cli/build.gradle.kts` の `distTar` / `distZip` の `eachFile` を「トップ階層を `migraphe` に置換」から「トップ階層 (`migraphe-<version>/`) を丸ごと除去」に変更 (`replaceFirst(Regex("^migraphe-[^/]+/"), "")`)。結果アーカイブは `bin/` `lib/` がルート直下に並ぶ。これで mise の github バックエンドが追加オプション無しで `mise use github:kakusuke/migraphe` で取り込める (github バックエンドは展開ルート直下の `bin/` を優先探索し、起動スクリプトの `../lib` 参照も同ルートで解決)。実ビルド + 展開 + `bin/migraphe --version` で動作確認済み。
  - **Breaking note**: 素の `curl ... | tar xz` がカレントに `bin/` `lib/` を直接展開するようになった (旧: `migraphe/` ディレクトリ作成)。`README*.md` / `docs/USER_GUIDE*.md` の手動インストール手順を展開先ディレクトリ指定 (`tar xz -C` / `unzip -d`) + mise 推奨に書き換え。
  - **Version bump 0.2.1 → 0.3.0**: 0.x の破壊的変更は MINOR を上げる慣習 (Cargo/npm の `^` 互換境界) に従った。SemVer 2.0.0 §4 は `0.x` で「anything MAY change」とするのみで増分ルールは規定しないため、これは spec 要求ではなく慣習。`gradle.properties` + 全 docs/sample の `0.2.1`/`v0.2.1` を一括置換。
  - **Release procedure 明文化**: バージョン bump 時に `gradle.properties` を忘れがちな問題に対し、`CONTRIBUTING.md` に "Release procedure" セクションを新設 (gradle.properties が canonical、docs/sample は cosmetic、tag push で `release.yml` 起動) + 0.x の MINOR 扱いの注記を追加。`CLAUDE.md` の Session End Procedure にも version bump 時の `gradle.properties` 注意を追記。
  - **Doc/config-only change**: 本番 Java コードは無変更。
