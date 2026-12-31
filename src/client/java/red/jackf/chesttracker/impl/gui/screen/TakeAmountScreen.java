package red.jackf.chesttracker.impl.gui.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import red.jackf.chesttracker.impl.server.ClientTakeAreas;
import red.jackf.chesttracker.impl.server.InventoryCapacity;
import red.jackf.chesttracker.impl.server.RemoteTake;

/**
 * Small dialog that lets the player pick how many items to take before the command is sent.
 * Maximum amount dynamically matches {@code min(availableInMarkedAreas, realInventoryFreeSpace)}.
 */
public class TakeAmountScreen extends Screen {
    private static final Component TITLE = Component.translatable("chesttracker.take.title");
    private static final Component AMOUNT = Component.translatable("chesttracker.take.amount");

    private final ItemStack stack;
    private final int max;
    private int amount;

    private AmountSlider slider;
    private EditBox amountBox;
    private boolean syncing;

    public TakeAmountScreen(ItemStack stack) {
        super(TITLE);
        this.stack = stack.copy();
        int freeSpace = InventoryCapacity.freeSpaceFor(Minecraft.getInstance().player, this.stack);
        int available = ClientTakeAreas.canShowAndUse()
                ? ClientTakeAreas.countTakeable(this.stack)
                : this.stack.getCount();
        this.max = Math.max(0, Math.min(available, freeSpace));
        this.amount = this.max;
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        int cy = this.height / 2;

        this.slider = this.addRenderableWidget(new AmountSlider(cx - 100, cy - 32, 200, 20));

        this.amountBox = this.addRenderableWidget(new EditBox(this.font, cx - 30, cy - 4, 60, 18, AMOUNT));
        this.amountBox.setValue(Integer.toString(this.amount));
        this.amountBox.setFilter(text -> text.isEmpty() || text.matches("\\d{1,6}"));
        this.amountBox.setResponder(text -> {
            if (this.syncing) return;
            try {
                int value = Integer.parseInt(text.trim());
                setAmount(this.max <= 0 ? 0 : Math.max(1, Math.min(value, this.max)), true);
            } catch (NumberFormatException ignored) {
                // keep the previous value while the field is empty or mid-typing
            }
        });

        this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> {
            // If max is 0 (non-OP, outside marked areas, or inventory full), send 1 so the server
            // returns the authoritative explanation message.
            int requestCount = this.amount > 0 ? this.amount : 1;
            RemoteTake.request(this.stack.copyWithCount(requestCount));
            this.onClose();
        }).bounds(cx - 100, cy + 40, 95, 20).build());

        this.addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> this.onClose())
                .bounds(cx + 5, cy + 40, 95, 20).build());
    }

    /** Update the amount, optionally reflecting it in the field the user is typing in. */
    private void setAmount(int value, boolean fromField) {
        this.amount = this.max <= 0 ? 0 : Math.max(1, Math.min(value, this.max));
        if (!fromField && this.amountBox != null) {
            this.syncing = true;
            this.amountBox.setValue(Integer.toString(this.amount));
            this.syncing = false;
        }
        if (this.slider != null) this.slider.setSliderAmount(this.amount);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);

        int cx = this.width / 2;
        int cy = this.height / 2;

        graphics.drawCenteredString(this.font, this.title, cx, cy - 68, 0xFFFFFF);
        graphics.drawCenteredString(this.font, AMOUNT, cx, cy - 48, 0xA0A0A0);
        graphics.drawCenteredString(this.font, this.stack.getHoverName(), cx, cy + 22, 0xFFFFFF);

        int iconX = cx - 130;
        graphics.renderItem(this.stack, iconX, cy + 16);
        graphics.renderItemDecorations(this.font, this.stack, iconX, cy + 16, Integer.toString(this.amount));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Slider whose value can be set from outside; {@code setValue} is protected in the superclass. */
    private final class AmountSlider extends AbstractSliderButton {
        private AmountSlider(int x, int y, int width, int height) {
            super(x, y, width, height, Component.literal(Integer.toString(amount)),
                    max <= 1 ? (max == 0 ? 0.0 : 1.0) : (double) (amount - 1) / (double) (max - 1));
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal(Integer.toString(amountFromValue())));
        }

        @Override
        protected void applyValue() {
            setAmount(amountFromValue(), false);
        }

        private int amountFromValue() {
            if (max <= 0) return 0;
            if (max == 1) return 1;
            return 1 + (int) Math.round(this.value * (max - 1));
        }

        private void setSliderAmount(int value) {
            this.value = max <= 1 ? (max == 0 ? 0.0 : 1.0) : (double) (value - 1) / (double) (max - 1);
            updateMessage();
        }
    }
}
