package dev.kizuna.inventoryui.workspace;

/**
 * 新版 E 背包左侧入口栏被玩家拖到的位置：底板左上角，GUI 像素。
 * 没有这一项就是缺省位置；画的时候按当时的屏幕大小夹回屏幕内，存的值本身不改。
 */
public record RailPosition(int x, int y) {}
