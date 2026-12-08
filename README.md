# Pocket Cosmos v0.1

Android 8.0（API 26）以降で動くピクセルアートの太陽系時計です。ホーム画面には太陽と8惑星、24時間表記の時刻、日付と曜日を表示します。

## インストールとウィジェットの追加

1. スマートフォンのファイルアプリで `app-debug.apk` を開きます。確認画面が表示されたら、APKを開いたアプリに「この提供元のアプリを許可」を設定してインストールします。
2. ホーム画面の空き場所を長押しし、**ウィジェット → Pocket Cosmos** を選びます。ウィジェットを長押しして、4×2から4×3などにサイズを変更できます。配置できるセル数は、ホームアプリのグリッド設定にも依存します。
3. ウィジェットをタップするとシミュレーターが開きます。惑星をタップすると詳細が表示されます。速度と一時停止の状態は配置した全ウィジェットで共通です。
4. **ウィジェット設定**で惑星画像の更新間隔を30分・1時間・6時間から選べます。

署名鍵が違うデバッグAPKを上書きできないときは、必要に応じて旧版をアンインストールしてから入れ直します。アンインストールすると配置済みウィジェットと設定も削除されます。

## スマートフォンからGitHub Actionsでビルド

既存のGitHubリポジトリでは、ブラウザで **Actions → Android debug APK → Run workflow** を開き、ブランチに `v0.1` を選んで実行します。別のリポジトリに登録した場合は、登録先のブランチを選びます。完了画面の **Artifacts → Pocket-Cosmos-v0.1-debug** をダウンロードし、ZIPを展開すると `app-debug.apk` が入っています。操作ボタンが見当たらない場合は、ブラウザのPC版表示を試してください。

GitHubの **Code → Download ZIP** でv0.1のソースをダウンロードできます。ダウンロードしたZIPを `Pocket-Cosmos-v0.1-source.zip` に変更し、Androidの `Download` に入れた場合は、スマートフォンのTermuxからGitHubの空リポジトリへ登録できます。`termux-setup-storage` でファイルアクセスを許可してください。

```sh
pkg install git gh unzip
termux-setup-storage
mkdir -p ~/pocket-cosmos
unzip ~/storage/downloads/Pocket-Cosmos-v0.1-source.zip -d ~/pocket-cosmos
cd ~/pocket-cosmos/OWSAA-0.1
gh auth login --hostname github.com --git-protocol https --web --scopes workflow
gh auth setup-git
git init -b main
git config user.name "GitHubで使う名前"
git config user.email "GitHubで使うメールアドレス"
git add .
git update-index --chmod=+x gradlew
git commit -m "Add Pocket Cosmos v0.1"
git remote add origin https://github.com/アカウント名/リポジトリ名.git
git push -u origin main
```

ローカルでビルドする場合はJDK 17とAndroid SDK Platform 35、Build Tools 35.0.0を用意します。

```sh
./gradlew testDebugUnitTest assembleDebug
```

APKの出力先は `app/build/outputs/apk/debug/app-debug.apk` です。

## 動作

公転速度の初期値は10,000倍です。公転周期とDataStoreに保存した時刻から円軌道上の位置を計算します。初期位相、表示サイズ、軌道間隔は観賞用です。時計は端末のローカルタイムゾーンに追従します。WorkManagerの画像更新はAndroidの省電力制御により遅れることがあります。
