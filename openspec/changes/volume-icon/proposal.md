## Why

最下面那排的音量目前寫成「音量 08 / 30」。「音量」兩個字在車機上佔了不少寬度，而且和左邊的播放時間、中間的日期一樣都是文字，一眼掃過去不容易分辨哪一段是音量。換成喇叭圖示比較好認，也比較省空間。

## What Changes

- 最下面那排的音量，把「音量」兩個字換成喇叭加聲波的圖示，後面的數字格式不變（`08 / 30`）。
- 聲波的數量表示音量大小：音量 0 沒有聲波，不超過預設音量一道，超過預設音量兩道。預設音量沒開時，有聲音就是兩道。
- 圖示和數字同色：平常是次要的文字顏色，調音量時和數字一起變亮。

## Capabilities

### New Capabilities

（無）

### Modified Capabilities

- `control-screen`: 「調整與顯示音量」的音量顯示從文字加數字改成圖示加數字；「顯示日期與星期」裡提到音量文字的情境跟著改。

## Impact

- `app/src/main/kotlin/.../SpeakerDrawable.kt`（新增）：用 Canvas 畫的喇叭圖示。
- `MainActivity.kt`：把圖示掛在音量數字左邊，變色時一起變。
- `strings.xml`：`volume_level` 拿掉「音量」兩個字。
- README、RELEASE.md、截圖。
