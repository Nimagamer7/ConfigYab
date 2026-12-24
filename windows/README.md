# Config Yab - Windows Edition

نسخه دسکتاپ ویندوز برنامه **Config Yab** که بدون نیاز به هیچ کتابخانه اضافی Python اجرا می‌شود، مجهز به **تست واقعی (Real Delay) با Xray-core** است و تمام کانفیگ‌های موجود را بدون محدودیت تعداد تست می‌کند.

## ویژگی‌های کلیدی
- تست واقعی **Real Delay** با `xray.exe` (و سازنده استاندارد Xray v26 بدون خطای `allowInsecure`)
- پیش‌فیلتر موازی TCP و اجرای هم‌زمان تست واقعی روی **همه کانفیگ‌های لیست**
- نمایش فقط عدد پینگ (بدون برچسب `REAL`) و نمایش `timeout` برای موارد ناموفق
- دکمه **Stop** برای توقف فوری و دکمه **Test Selected** برای تست تکی
- شناسایی خودکار `xray.exe` کنار برنامه، داخل فایل `.exe` یا از `PATH`

## اجرای مستقیم با Python
فایل `xray.exe` را کنار `windows/config_yab_win.py` قرار دهید (یا در برنامه روی `Locate xray.exe` بزنید) و اجرا کنید:
```powershell
python windows/config_yab_win.py
```

## ساخت فایل `.exe` روی ویندوز (همراه با `xray.exe`)
```powershell
pip install pyinstaller
pyinstaller --onefile --windowed --name ConfigYab --add-binary "xray.exe;." windows/config_yab_win.py
```
فایل خروجی در پوشه `dist/ConfigYab.exe` ساخته می‌شود. همچنین با push به GitHub، فایل `ConfigYab.exe` همراه با آخرین نسخه رسمی `xray.exe` به‌صورت خودکار ساخته و منتشر می‌شود.
