# Menu-only patch (không đụng module gốc)

Chỉ chép 3 file này vào repo hiện tại của bạn:
- `src/main/java/vn/autotrade/HadesSplashScreen.java`
- `src/main/java/vn/autotrade/HadesTitleScreen.java`
- `src/main/java/vn/autotrade/mixin/TitleScreenMixin.java`

Sau đó mở file `autotrade.mixins.json` **của bạn** và thêm `"TitleScreenMixin"` vào danh sách mixin hiện có.
