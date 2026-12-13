# TV Shortcut Maker

Генератор отдельных **APK-ярлыков для Android TV / Google TV**, чтобы любой сайт или установленное мобильное (sideloaded) приложение появлялось отдельной плиткой прямо на главном экране телевизора.

## Как создать ярлык прямо с GitHub (даже с телефона)
1. Открой вкладку **Actions → Build TV Shortcut APK → Run workflow**.
2. Заполни поля:
   - **app_name** — название плитки (например, `Telegram`, `Glovo`, `Rozetka`).
   - **target_type**:
     - `url` — откроет сайт на весь экран в WebView.
     - `package` — запустит уже установленное на ТВ приложение (по его `packageName`, например `org.telegram.messenger`).
   - **target_value** — ссылка (`https://...`) или `packageName`.
   - **icon_url** *(необязательно)* — прямая ссылка на картинку PNG/JPG. Если оставить пустым, плитка сгенерируется автоматически.
   - **bg_color** *(необязательно)* — цвет фона плитки в HEX (например `#1a233a`).
3. Через ~20 секунд скачай готовый `tv-shortcut.apk` из раздела **Artifacts** и установи на телевизор.

## Локальный запуск
```bash
python3 generate_apk.py --name "Glovo" --type url --target "https://glovoapp.com" --color "#00a082"
```
