# NetControl

تطبيق أندرويد (Kotlin + Jetpack Compose) لإدارة ومراقبة أجهزة الراوتر ومقويات الشبكة محلياً وعن بُعد مع واجهة عربية زجاجية تدعم 120Hz وتخزين محلي مشفّر بتشفير هجين Post-Quantum (`ML-KEM-768 + HKDF-SHA256 + AES-256-GCM`).

## أبرز المميزات
- **دعم Zyxel (V550 / DAL API):** قراءة حالة خط VDSL/ADSL، الأجهزة المتصلة، إعدادات Wi-Fi (2.4GHz / 5GHz)، DDNS، DHCP، NAT، DNS، جدار الحماية، الرقابة الأبوية، والسجلات.
- **دعم متعدد الموديلات:** Huawei (`EchoLife DG8045`, `DN8245V-56`, `HG8245*`, `EG8145*`), ZTE (`ZXHN H168N/H188A/F670L`), FiberHome, Nokia, TP-Link، بالإضافة إلى وضع المتصفح الذكي بالدخول التلقائي.
- **أدوات الشبكة:** اختبار سرعة عبر Fast.com، اختبار Ping، مقارنة خوادم DNS، فحص قوة إشارة الواي فاي، فحص الأجهزة على الشبكة، وعارض كود المصدر داخل التطبيق.
- **الأمان والخصوصية:** تشفير محلي بالـ Android Keystore + `ML-KEM-768`، بدون إرسال أي بيانات اعتماد لخوادم خارجية.

## البناء
```bash
gradle assembleDebug --no-daemon --max-workers=2
```
- `minSdk = 24` (Android 7.0+)
- `targetSdk = 35` (Android 15/16)
