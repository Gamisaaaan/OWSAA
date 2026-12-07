# Pocket Cosmos v0.5

Android 8.0（API 26）以降で動くピクセルアートの太陽系時計です。ホーム画面には太陽と8惑星、24時間表記の時刻、日付と曜日を表示します。

## インストールとウィジェットの追加

1. スマートフォンのファイルアプリで `app-debug.apk` を開きます。確認画面が表示されたら、APKを開いたアプリに「この提供元のアプリを許可」を設定してインストールします。
2. ホーム画面の空き場所を長押しし、**ウィジェット → Pocket Cosmos** を選びます。ウィジェットを長押しして、4×2から4×3などにサイズを変更できます。
3. ウィジェットをタップするとシミュレーターが開きます。惑星をタップすると詳細が表示されます。速度と一時停止の状態は配置した全ウィジェットで共通です。
4. **ウィジェット設定**で惑星画像の更新間隔を30分・1時間・6時間から選べます。

## 音楽と公転を同期する

シミュレーターで **曲を選ぶ** を押し、端末内の音声ファイルを選びます。再生中は低音やビートに合わせて公転速度が変わり、外側の惑星も目に見えて動きます。そのままホーム画面に戻ると、画面点灯中はウィジェットの惑星画像を通常の更新間隔を待たずに毎秒最大約12回更新します。実際の表示頻度はランチャーや端末によって変わります。

公転速度が変わるときは、惑星がその時点の位置から動き続けます。音楽はアプリ内や再生通知から停止でき、再生が終わると通常の更新間隔と速度に戻ります。マイク権限は不要です。選んだ曲の音をPocket Cosmos内で分析します。

### Spotifyなど他のアプリとの連動

1. Pocket Cosmosの **音楽と同期 → Spotifyなどの再生と連動** をオンにします。
2. **通知へのアクセスを開く** を押し、Androidの設定で **Pocket Cosmos** を許可します。Androidが制限付き設定としてブロックする場合は、端末の **アプリ情報 → ⋮ → 制限付き設定を許可** を確認してください。
3. Spotifyなどで曲を再生し、ホーム画面に戻ります。再生を始めると惑星が徐々に速く回り、一時停止すると通常の速度に戻ります。

外部アプリの連動では、Androidの再生状態を使用します。音声の取り込み、Spotifyへのログイン、マイク権限は不要です。再生状態をAndroidに公開するアプリに対応します。Pocket Cosmosで曲を再生している間は、アプリ内の曲が優先されます。

画面を点灯したりアプリに戻ったりすると、再生状態とウィジェットの更新を再確認します。一時的に接続や画像の更新が途切れた場合は自動で再試行します。

署名鍵が違うデバッグAPKを上書きできないときは、必要に応じて旧版をアンインストールしてから入れ直します。アンインストールすると配置済みウィジェットと設定も削除されます。

## スマートフォンからGitHub Actionsでビルド

ソース一式をGitHubリポジトリの既定ブランチに登録し、ブラウザで **Actions → Android debug APK → Run workflow** を選びます。完了画面の **Artifacts → Pocket-Cosmos-debug** をダウンロードし、ZIPを展開すると `app-debug.apk` が入っています。操作ボタンが見当たらない場合は、ブラウザのPC版表示を試してください。

ソースZIPをAndroidの `Download` に入れた場合は、スマートフォンのTermuxからGitHubの空リポジトリへ登録できます。`termux-setup-storage` でファイルアクセスを許可してください。

```sh
pkg install git gh unzip
termux-setup-storage
mkdir -p ~/pocket-cosmos
unzip ~/storage/downloads/Pocket-Cosmos-v0.5-source.zip -d ~/pocket-cosmos
cd ~/pocket-cosmos
gh auth login --hostname github.com --git-protocol https --web
gh auth setup-git
git init -b main
git config user.name "GitHubで使う名前"
git config user.email "GitHubで使うメールアドレス"
git add .
git update-index --chmod=+x gradlew
git commit -m "Add Pocket Cosmos"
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
