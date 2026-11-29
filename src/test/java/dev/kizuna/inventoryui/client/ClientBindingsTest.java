package dev.kizuna.inventoryui.client;

import static org.junit.jupiter.api.Assertions.*;

import dev.kizuna.inventoryui.registry.FrameworkCatalog;
import dev.kizuna.inventoryui.window.UiWindowDefinition;
import net.minecraft.resources.Identifier;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

class ClientBindingsTest {
    private ClientBindings bindings() {
        return new ClientBindings(
                FrameworkCatalog.Module.of(
                        "example:module",
                        Set.of(),
                        new FrameworkCatalog.SlotBar(
                                "example:quick",
                                List.of(new FrameworkCatalog.Slot("example:one", "action")))));
    }

    @Test
    void requiresDeclaredRendererAndRejectsCrossModuleBinding() {
        var bindings = bindings();
        assertThrows(
                IllegalArgumentException.class,
                bindings::freeze,
                "declaring a bar without renderer must fail at startup");
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        bindings.slotBar(
                                "other:quick",
                                slot -> new ClientBindings.SlotContent("x", () -> {})),
                "a module may not replace another module's binding");
    }

    @Test
    void registrationFreezesAndRejectsDuplicates() {
        var bindings = bindings();
        bindings.slotBar("example:quick", slot -> new ClientBindings.SlotContent("one", () -> {}));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        bindings.slotBar(
                                "example:quick",
                                slot -> new ClientBindings.SlotContent("two", () -> {})));
        bindings.freeze();
        assertThrows(
                IllegalStateException.class,
                () ->
                        bindings.slotBar(
                                "example:quick",
                                slot -> new ClientBindings.SlotContent("three", () -> {})));
    }

    @Test
    void entryIconsBindOnlyOwnFeaturesWithNonNegativeOrder() {
        // 入口列只收本模块声明过的功能；排位小于零是登记写错了，启动时就报。
        var window = new UiWindowDefinition("example:window", "example:window", 40, 40,
                Set.of(UiWindowDefinition.Capability.WINDOW));
        var bindings = new ClientBindings(FrameworkCatalog.Module.of("example:module", Set.of(),
                new FrameworkCatalog.Window(window),
                new FrameworkCatalog.Feature("example:open", "打开", "测试", "example:icon", "example:window")));
        var icon = Identifier.fromNamespaceAndPath("example", "open");
        assertThrows(IllegalArgumentException.class, () -> bindings.entry("other:open", 0, icon));
        assertThrows(IllegalArgumentException.class, () -> bindings.entry("example:open", -1, icon));
        bindings.entry("example:open", 0, icon);
        assertThrows(IllegalArgumentException.class, () -> bindings.entry("example:open", 1, icon));
        assertEquals(new EntryIcon("example:open", 0, icon), bindings.entries.get("example:open"));
    }
}
