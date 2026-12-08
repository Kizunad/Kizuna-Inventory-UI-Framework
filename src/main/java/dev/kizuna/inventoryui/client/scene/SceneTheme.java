package dev.kizuna.inventoryui.client.scene;

/**
 * 示范面板的配色，都是带透明度的 ARGB。宿主界面用自己的一套颜色时传一份进来，面板就和周围是一个样子。
 *
 * @param stageTop 示范画面背景的上沿颜色
 * @param stageBottom 示范画面背景的下沿颜色
 * @param frame 画面和按钮的边线
 * @param text 正文
 * @param mutedText 次要的字：没轮到的步骤、提示
 * @param accent 当前步骤、进度条、按下的按键
 * @param rowHover 鼠标停着的那一行的底色
 * @param rowCurrent 当前步骤那一行的底色
 * @param panel 「详细」和标签的底色
 * @param panelText 画面里的字：标签、「详细」、按键提示。它们垫着 {@code panel} 或者直接压在画面上，
 *                  画面是深的，所以浅色纸面的界面里这个颜色也要亮，不能跟着正文用墨色
 */
public record SceneTheme(
        int stageTop,
        int stageBottom,
        int frame,
        int text,
        int mutedText,
        int accent,
        int rowHover,
        int rowCurrent,
        int panel,
        int panelText) {

    /** 深色底上用的一套。 */
    public static final SceneTheme DARK = new SceneTheme(
            0xFF1B2330, 0xFF0E131B, 0xFF3A4658, 0xFFE8EDF4, 0xFF8E9AAB, 0xFF6FD3C0, 0x28FFFFFF, 0x386FD3C0,
            0xE0101620, 0xFFE8EDF4);

    /** 浅色纸面上用的一套。 */
    public static final SceneTheme PAPER = new SceneTheme(
            0xFF2A2C33, 0xFF17181D, 0xFF8C7B62, 0xFF3A3024, 0xFF85745C, 0xFF2F8F7F, 0x18000000, 0x302F8F7F,
            0xE01B1C22, 0xFFF1E7D2);
}
