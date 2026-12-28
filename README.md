# AvatarPing

کلاینت بومی اندروید برای اتصال به سرورهای پراکسی و VPN مبتنی بر Xray-core. AvatarPing با استفاده از سرویس VPN اندروید، ترافیک دستگاه را از پیکربندی سرور انتخاب‌شده عبور می‌دهد.

[دانلود آخرین نسخه APK](https://github.com/johnfrainey/avatar-ping-vpn/releases/latest) · [گزارش مشکل](https://github.com/johnfrainey/avatar-ping-vpn/issues)

## امکانات

- پشتیبانی از پیکربندی‌های VLESS، VMess، Trojan، Shadowsocks، SOCKS و HTTP
- افزودن سرور و همگام‌سازی اشتراک
- نمایش وضعیت اتصال، سرعت و مصرف ترافیک
- اتصال مجدد خودکار، در صورت فعال بودن در تنظیمات
- انتخاب برنامه‌های مشمول یا مستثنا از VPN
- رابط فارسی و انگلیسی و گزارش‌های اتصال

## نصب و اتصال

1. از [بخش Releases](https://github.com/johnfrainey/avatar-ping-vpn/releases/latest) فایل `app-release.apk` را دانلود و نصب کنید. حداقل نسخه اندروید ۷ است.
2. برنامه را باز کنید و پیکربندی یا لینک اشتراک معتبر خود را اضافه کنید.
3. سرور را انتخاب کرده و دکمه اتصال را بزنید. درخواست مجوز VPN اندروید را تأیید کنید.
4. اگر اتصال قطع شد، بخش گزارش‌ها را بررسی کنید. هنگام گزارش مشکل، نسخه اندروید، نسخه برنامه و پیام‌های مرتبط را همراه با حذف اطلاعات حساس ارسال کنید.

برای استفاده به سرور یا اشتراک معتبر نیاز دارید. پایداری اتصال به شبکه و سرور نیز وابسته است.

## ساخت از سورس

کد اندروید در پوشه [android](android/) قرار دارد. برای ساخت محلی به JDK 17، Gradle، Android SDK و NDK و Go نیاز است. اسکریپت‌های ساخت هسته‌های بومی و بررسی کتابخانه‌ها در `android/scripts` هستند.

```bash
cd android
bash scripts/build-xray-aar.sh
bash scripts/build-hevtun.sh
bash scripts/verify-native-libs.sh
gradle testDebugUnitTest
gradle assembleDebug
```

برای ساخت خودکار، گردش کار [AvatarPing Android Build](.github/workflows/android-build.yml) را در بخش Actions ببینید. انتشار نسخه امضاشده به تنظیم کلیدهای امضای مخزن نیاز دارد.

## ساختار پروژه

- `android/app` و `android/ui` — برنامه و رابط Jetpack Compose
- `android/config` و `android/subscription` — پردازش پیکربندی و اشتراک
- `android/vpn` و `android/xray` — سرویس VPN و ارتباط با هسته
- `android/core`، `android/domain` و `android/data` — مدل‌ها، قراردادها و ذخیره‌سازی
- `android/native` — پل بومی Xray و ابزارهای ساخت

## فناوری‌ها

Kotlin، Jetpack Compose، Android VpnService، [Xray-core](https://github.com/XTLS/Xray-core) و [hev-socks5-tunnel](https://github.com/heiher/hev-socks5-tunnel).
