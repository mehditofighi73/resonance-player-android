# Resonance Player

پخش‌کنندهٔ موسیقی بومی اندروید، نوشته‌شده با Java و XML؛ بدون Flutter، React Native، WebView یا سرویس ابری.

## امکانات فعلی

- اسکن و نمایش فایل‌های موسیقی محلی دستگاه
- پخش پس‌زمینه با سرویس مستقل، کنترل اعلان و MediaSession
- صف پخش، جابه‌جایی و ذخیره/بازیابی صف
- جست‌وجو، علاقه‌مندی‌ها و پلی‌لیست‌ها
- اکولایزر، کاور آلبوم و کش تصاویر
- تایمر خواب و توقف پخش پس از پایان آهنگ فعلی
- آمار پخش روزانه

## ساخت محلی

پیش‌نیازها: JDK 17 و Android SDK (API 36).

```bash
./gradlew assembleDebug
```

خروجی:

`app/build/outputs/apk/debug/app-debug.apk`

## ساخت نسخهٔ امضاشده

نسخهٔ Release با یک کلید ثابت ساخته می‌شود. فایل keystore و مقادیر امضا نباید وارد Git شوند.

متغیرهای محیطی موردنیاز:

- `ANDROID_KEYSTORE_PATH`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

```bash
./gradlew assembleRelease
```

در GitHub Actions، همین مقادیر از Secrets خوانده می‌شوند. اجرای workflow دستی، APK امضاشده را به‌عنوان Artifact می‌سازد. انتشار tag با الگوی v* علاوه بر ساخت و بررسی امضا، GitHub Release و APK را منتشر می‌کند.

## GitHub Actions

- Android CI: بررسی ساخت و ساخت APK آزمایشی در push، pull request یا اجرای دستی.
- Android Signed Release: ساخت APK امضاشده، بررسی گواهی و SHA-256 و انتشار خودکار هنگام push کردن tag نسخه.

نام و شناسهٔ پکیج برای سازگاری نصب حفظ شده‌اند: Resonance Player و com.resonance.player.

## وضعیت

این مخزن از سورس آرشیو دریافت‌شده بازسازی شده است. موفقیت ساخت CI و نصب/آزمون روی دستگاه واقعی باید پیش از معرفی عمومی نسخهٔ پایدار تأیید شود. جزئیات آزمون و آماده‌سازی انتشار در docs/RELEASE_CHECKLIST.md آمده است.
