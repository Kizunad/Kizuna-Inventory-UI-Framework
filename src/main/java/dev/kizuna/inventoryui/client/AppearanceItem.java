package dev.kizuna.inventoryui.client;

/**
 * 框架自带的「外观」格：点开是新版外观菜单里的几项（图标风格、主题、窗口动画、恢复布局）。
 * 排位 85，在 Meridian 登记的「设置」（90）上面、「外壁储备」（80）下面。
 */
enum AppearanceItem implements RailItem {
    INSTANCE;

    static final String KEY = "kiui:appearance";
    private static final int ORDER = 85;

    @Override
    public int order() {
        return ORDER;
    }

    @Override
    public String key() {
        return KEY;
    }
}
