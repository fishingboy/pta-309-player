# PTA-309 Player

給 ASUKA PTA-309D 車機用的播放控制 app。手機用藍牙連上車機播音樂或 YouTube 時，在車機螢幕上用特大按鈕控制：上一首、播放／暫停、下一首、音量加減，中間顯示目前播放的資訊。車機的 Android 版本太舊，市面上的 app 多半裝不起來，所以自己寫。

> 狀態：**可以用了**。目前的版本是 0.8.1，下面列的功能除了 0.8.1 的音量圖示以外，都在實車上確認過（2027-01-02）。各版本更新了什麼見 [RELEASE.md](RELEASE.md)。

## 目標裝置

| 項目 | 值 |
| --- | --- |
| 廠牌／型號 | ASUKA PTA-309D (vB1 u1.5.18) |
| 韌體版本 | 1.12.19 (TW) |
| Android 版本 | 4.2.2（API 17） |
| 螢幕解析度 | 1024×600，橫式 |
| 螢幕密度 | 1.5（HDPI，240 dpi），換算約 683×400 dp |
| 安裝 APK | 可以，開「未知來源」 |

Android 版本與解析度來自車機上 Car Launcher 的「關於」畫面（2027-01-01）。

## 功能

- 下排三個特大按鈕：上一首、播放／暫停、下一首
- 上排整塊是資訊區，點左半邊音量減少、點右半邊音量加大，按住可連續調整
- 預設音量：切回這個畫面時，音量如果比設定的值大就自動降回來（不會調大）。長按右下角的音量數字可以設定，預設關閉
- 手機換了一個 app 播放時（例如從有聲小說換到音樂）也會套用預設音量。車機看不到手機上是哪個 app，這是從「播放中斷後換了曲目」猜的，可以在設定裡單獨關掉
- 畫面中間顯示時鐘、歌名、歌手、專輯、播放進度與音量，最下面一排有今天的日期與星期
- 播放／暫停鈕的圖示跟著實際狀態切換，在手機上操作也會同步
- 控制對象是手機經由藍牙播放的聲音，不是車機上的檔案

## 畫面配置

只有一個畫面，橫式、全螢幕。

![控制畫面：上排是時鐘與曲目資訊，下排是上一首、播放／暫停、下一首](docs/screenshot.png)

點資訊區的左半邊是音量 −，右半邊是音量 +。按下時那半邊會變成藍色的按鈕，中間用大字顯示目前音量：

![調整音量時：右半邊變成藍色的音量加按鈕，中間顯示大字的音量數字](docs/screenshot-volume.png)

截圖來自 Android 4.2.2 模擬器（1024×600），曲目是範例資料；模擬器的音量上限是 15，實車是 30。圖上的時間與日期是模擬器的（格林威治時間），不是截圖當下的本地時間。

設計原則：

- **整個畫面都能按**：下排是三顆大按鈕，上排整塊都是音量的觸控區，開車時不用看也按得到。
- **播放與暫停合成一顆**：同一個位置切換，按鈕可以做得更大。
- **位置固定**：左邊往前或減少、右邊往後或增加，上排音量、下排切歌與播放。
- **音量不佔版面**：音量是最不需要看的操作，所以不給它獨立的按鈕，整個資訊區左右兩半就是觸控區，只留很淡的喇叭圖示提示位置，空間讓給時鐘與歌名。
- **深色底、高對比**：夜間不刺眼。
- **按下有明顯回饋**：下排的按鈕整顆變成藍色；音量觸控區則是喇叭圖示從虛影變成實體，後面浮出藍色的圓角色塊。
- **按鈕之間留間隔**：避免車子晃動時按到隔壁。

## 怎麼控制藍牙播放

Android 4.2.2 沒有公開的方法可以控制藍牙來源的播放，而這台車機的藍牙音樂也不走 Android 的媒體按鍵。實車試過三種標準做法都沒有反應：廣播 `ACTION_MEDIA_BUTTON`、注入按鍵、用反射呼叫 `IAudioService.dispatchMediaKeyEvent`。

車機的主晶片是 AutoChips，原廠藍牙程式用的是系統內建的 `com.autochips.bluetooth.avrcpct.BluetoothAvrcpCtPlayerManage`。這個類別不在 Android SDK 裡，但第三方 app 可以用反射載入，所以這個 app 跟原廠程式走同一條路：

| 功能 | 做法 |
| --- | --- |
| 播放、暫停、上一首、下一首 | `getInstance(context)` 取得控制物件，呼叫 `sendAvrcpCommand(int)`：1 播放、2 暫停、3 上一首、4 下一首 |
| 歌名、歌手、專輯 | 接收廣播 `…AvrcpCtPlayerUtility.action.ACTION_MEDIA_DATA_UPDATE` |
| 進度與播放狀態 | 接收廣播 `…AvrcpCtPlayerUtility.action.ACTION_PLAYBACK_DATA_UPDATE`，約每秒一次 |
| 播放狀態（另一個來源） | 接收廣播 `android.bluetooth.profilemanager.action.PROFILE_CHANGED`，藍牙音訊（`Bluetooth_A2DP_SINK`）的狀態是 15 時表示正在播放 |
| 開始與停止回報 | 畫面回到前景時呼叫 `notifyResume()`，離開時呼叫 `notifyRevoke()` |
| 音量 | Android 標準的 `AudioManager.adjustStreamVolume` |

這些介面是在車機上跑探測版、再分析原廠藍牙程式找出來的。探測版的程式留在 `probe/bluetooth-control` 分支。

因為用的是車機廠商的介面，這個 app 只適用於這台車機，或其他同樣採用 AutoChips 藍牙程式的機種。

## 規格文件

畫面與行為的細節寫在 `openspec/specs/`，用 [OpenSpec](https://github.com/Fission-AI/OpenSpec) 管理：

| 規格 | 內容 |
| --- | --- |
| `control-screen` | 控制畫面：按鈕配置、時鐘、日期與星期、曲目資訊、音量觸控區 |
| `bluetooth-playback-control` | 透過車機原廠的藍牙介面送出指令、取得曲目與播放狀態 |
| `default-volume` | 預設音量：什麼時候套用、怎麼設定 |

每次改動的提案、設計與任務清單留在 `openspec/changes/archive/`。

## 技術選擇

| 項目 | 選擇 | 原因 |
| --- | --- | --- |
| 語言 | Kotlin | 標準函式庫不受 Android 版本限制 |
| 介面 | 傳統 View（XML layout） | Jetpack Compose 最低要 API 21 |
| 相依套件 | 不用 AndroidX | 新版 AndroidX 最低要 API 21～23 |
| `minSdk`／`targetSdk` | 17 | 車機是 Android 4.2.2；只側載到這台，不上架 |
| 按鈕圖示 | 用 Canvas 畫 | API 17 沒有向量圖，系統字型也沒有這些符號 |

API 17 沒有的東西：`MediaSession`、通知存取（API 18 以上才能讀別的 app 的播放資訊）、沉浸模式（API 19）。

## 開發與安裝

### 需要的工具

- Android Studio（內附 JDK），或只裝 Android SDK 加一份 JDK
- Android SDK：平台 `android-36`、建置工具 `36.1.0`
- 專案根目錄的 `local.properties` 要有 `sdk.dir`，指向 SDK 的位置；用 Android Studio 開啟專案時會自動產生，這個檔不進版控

建置工具的版本：Android Gradle Plugin 9.5.3、Gradle 9.9.4（由 wrapper 自動下載）。

### 建置

用 Android Studio 開啟專案後直接建置，或用命令列：

```
gradlew assembleDebug
```

沒有裝獨立的 JDK 時，先把 `JAVA_HOME` 指到 Android Studio 內附的 JDK（Windows 預設在 `C:\Program Files\Android\Android Studio\jbr`）。

APK 產生在 `app/build/dist/pta-309-player-<版本號>.apk`（例如 `pta-309-player-0.8.1.apk`）。

### 安裝到車機

擇一：

- 把 APK 放進 USB 隨身碟，在車機的檔案管理員點選安裝（需開啟「未知來源」）。
- 開啟 USB 偵錯後執行 `adb install -r app/build/dist/pta-309-player-<版本號>.apk`。

### 重新產生 app 圖示

```
python tools/make_icons.py
```

## 聲明

- **非官方產品**：這是個人自用的專案，和 ASUKA、AutoChips 或任何車機廠商都沒有關係，也沒有得到它們的授權或背書。文中提到的產品名稱與商標屬於各自的所有人，只用來說明這個 app 適用的機種。
- **不含原廠程式**：這個 repo 只有自己寫的程式，沒有收錄車機原廠的 APK 或程式碼。
- **行車安全**：開車時請專心看路。這個 app 把按鈕做大就是為了少看螢幕，但任何操作都該在安全的情況下進行。
- **風險自負**：安裝第三方 app 到車機可能影響保固或系統穩定。這個 app 只在作者自己的車機上測試過，不保證在其他機器上能用，使用後果由使用者自行承擔。

## 授權

以 [MIT License](LICENSE) 釋出：可以自由使用、修改與散布，但不提供任何保證。
