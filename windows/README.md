# Config Yab - Windows Edition

نسخه دسکتاپ ویندوز برنامه **Config Yab** که بدون نیاز به هیچ کتابخانه اضافی (فقط کتابخانه‌های استاندارد Python) اجرا می‌شود و با PyInstaller به فایل اجرایی `ConfigYab.exe` تبدیل می‌شود.

## اجرای مستقیم با Python
```powershell
python windows/config_yab_win.py
```

## ساخت فایل `.exe` روی ویندوز
```powershell
pip install pyinstaller
pyinstaller --onefile --windowed --name ConfigYab windows/config_yab_win.py
```
فایل خروجی در پوشه `dist/ConfigYab.exe` ساخته می‌شود.
