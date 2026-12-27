package com.xiaofeiwu.cookbook.rewards;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;


/**
 * Draws what is the player's own on a keepsake: the showpiece that turns slowly under the glass, the writing on the
 * certificate, and the golden words on the pennant. Client only.
 */
final class TrophyRenderer implements BlockEntityRenderer<TrophyBlockEntity> {

    private static final int INK = 0xFF3B2A1A, RED = 0xFFA8201A, SOFT = 0xFF6A5A42, GOLD = 0xFFFFD75A, GOLD_SHADE = 0xFF5A0E08;
    private static final float PAPER_FACE = -0.5F + 1.0F / 16 + 0.002F, CLOTH_FACE = -0.5F + 0.5F / 16 + 0.002F;

    private final ItemRenderer items;
    private final Font font;
    private float face;       // where the writing goes: set before each keepsake is drawn, on the one thread that draws

    TrophyRenderer(BlockEntityRendererProvider.Context context) {
        items = context.getItemRenderer();
        font = context.getFont();
    }

    @Override
    public void render(TrophyBlockEntity trophy, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = trophy.getBlockState();
        if (!(state.getBlock() instanceof TrophyBlock block) || trophy.getLevel() == null) {
            return;
        }
        if (!block.hangs()) {
            Item food = trophy.items().isEmpty() ? null : Rewards.food(trophy.items().get(0));
            if (food != null && state.is(Rewards.block("cloche"))) {
                // the showpiece under the glass, turning; each starts at its own angle so that a row of them is not a drill
                long time = trophy.getLevel().getGameTime();
                pose.pushPose();
                pose.translate(0.5, 0.44, 0.5);
                pose.mulPose(Axis.YP.rotationDegrees((time + partial) * 1.6F + trophy.getBlockPos().asLong() % 360));
                pose.scale(0.4F, 0.4F, 0.4F);
                items.renderStatic(new ItemStack(food), ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers, trophy.getLevel(), 0);
                pose.popPose();
            }
            return;
        }
        if (trophy.title().isEmpty()) {
            return;
        }
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-state.getValue(HorizontalDirectionalBlock.FACING).toYRot()));
        // from here +z looks out of the wall, x runs to the viewer's right
        if (state.is(Rewards.block("pennant"))) {
            face = CLOTH_FACE;
            pennant(trophy, pose, buffers, light);
        } else {
            face = PAPER_FACE;
            certificate(trophy, pose, buffers, light);
        }
        pose.popPose();
    }

    /** The certificate, as they are worded: to whom, for what, the rank large and red, the customary close, the day. */
    private void certificate(TrophyBlockEntity trophy, PoseStack pose, MultiBufferSource buffers, int light) {
        text(Component.translatable("reward.cookbook.cert_to", trophy.owner()), -0.34F, 0.128F, 0.0058F, 0.5F, INK, false, pose, buffers, light);
        text(Component.translatable("reward.cookbook.cert_for", trophy.line()), 0, 0.062F, 0.0056F, 0.7F, INK, true, pose, buffers, light);
        text(Component.literal(trophy.title()), 0, -0.012F, 0.0135F, 0.6F, RED, true, pose, buffers, light);
        text(Component.translatable("reward.cookbook.cert_close"), 0, -0.14F, 0.0056F, 0.5F, INK, true, pose, buffers, light);
        text(Component.literal(trophy.date()), -0.33F, -0.208F, 0.005F, 0.3F, SOFT, false, pose, buffers, light);
    }

    /** The pennant, two blocks wide and three tall around its block: the words of praise in two rows of large golden characters, who it is for above, who gave it below. */
    private void pennant(TrophyBlockEntity trophy, PoseStack pose, MultiBufferSource buffers, int light) {
        text(Component.translatable("reward.cookbook.pennant_to", trophy.owner()), 0, 1.13F, 0.012F, 1.2F, GOLD, true, pose, buffers, light);
        String words = trophy.title();
        int half = words.offsetByCodePoints(0, (words.codePointCount(0, words.length()) + 1) / 2);
        // a phrase with spaces in it (not Chinese) breaks at the space nearest the middle
        int space = words.indexOf(' ', Math.max(0, half - 1));
        if (space < 0) {
            space = words.lastIndexOf(' ');
        }
        String first = space > 0 ? words.substring(0, space) : words.substring(0, half), second = space > 0 ? words.substring(space + 1) : words.substring(half);
        golden(first, 0.93F, pose, buffers, light);
        golden(second, 0.4F, pose, buffers, light);
        // the two small lines stay above the point, where the cloth is still as wide as it gets
        text(Component.literal(trophy.line()), 0, -0.3F, 0.0105F, 1.26F, GOLD, true, pose, buffers, light);
        text(Component.translatable("reward.cookbook.pennant_from", trophy.date()), 0, -0.5F, 0.0095F, 1.26F, GOLD, true, pose, buffers, light);
    }

    /** A row of the large characters, with a dark edge under them so that they stand out of the cloth. */
    private void golden(String row, float y, PoseStack pose, MultiBufferSource buffers, int light) {
        Component text = Component.literal(row).withStyle(net.minecraft.ChatFormatting.BOLD);
        float scale = 0.055F;
        text(text, 0.014F, y - 0.014F, scale, 1.24F, GOLD_SHADE, true, pose, buffers, light);
        face += 0.001F;
        text(text, 0, y, scale, 1.24F, GOLD, true, pose, buffers, light);
        face -= 0.001F;
    }

    /** One line, made narrower if it is wider than {@code room} (in blocks). {@code y} is its top. */
    private void text(Component text, float x, float y, float scale, float room, int color, boolean centred, PoseStack pose, MultiBufferSource buffers, int light) {
        int width = font.width(text);
        float fit = width * scale > room ? room / width : scale;
        line(text.getVisualOrderText(), x, y - (scale - fit) * 4, fit, color, centred, pose, buffers, light);
    }

    private void line(FormattedCharSequence text, float x, float y, float scale, int color, boolean centred, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.translate(x, y, face);
        pose.scale(scale, -scale, scale);
        font.drawInBatch(text, centred ? -font.width(text) / 2.0F : 0, 0, color, false, pose.last().pose(), buffers, Font.DisplayMode.POLYGON_OFFSET, 0, light);
        pose.popPose();
    }
}
