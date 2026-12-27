package com.palettetint.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.palettetint.api.PaletteRule;
import com.palettetint.api.TetraTintAPI;
import com.palettetint.render.PaletteRuleManager;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Locale;

/** Admin and held-item commands for item-level palette rule assignments. */
public final class TetraTintCommands {
    private TetraTintCommands() {
    }

    public static void register(RegisterCommandsEvent event) {
        registerRoot(event, "palettetint");
        registerRoot(event, "tetratint");
    }

    private static void registerRoot(RegisterCommandsEvent event, String rootName) {
        event.getDispatcher().register(Commands.m_82127_(rootName)
                .requires(source -> source.m_6761_(2))
                .then(Commands.m_82127_("rule")
                        .then(Commands.m_82127_("get").executes(TetraTintCommands::getHeldRule))
                        .then(Commands.m_82127_("set")
                                .then(Commands.m_82129_("rule", StringArgumentType.word())
                                        .suggests((context, builder) -> suggestRules(builder))
                                        .executes(TetraTintCommands::setHeldRule)))
                        .then(Commands.m_82127_("clear").executes(TetraTintCommands::clearHeldRule)))
                .then(Commands.m_82127_("binding")
                        .then(Commands.m_82127_("set")
                                .then(Commands.m_82129_("item", StringArgumentType.word())
                                        .suggests((context, builder) -> suggestItems(builder))
                                        .then(Commands.m_82129_("rule", StringArgumentType.word())
                                                .suggests((context, builder) -> suggestRules(builder))
                                                .executes(TetraTintCommands::setBinding))))
                        .then(Commands.m_82127_("clear")
                                .then(Commands.m_82129_("item", StringArgumentType.word())
                                        .suggests((context, builder) -> suggestItems(builder))
                                        .executes(TetraTintCommands::clearBinding)))
                        .then(Commands.m_82127_("list").executes(TetraTintCommands::listBindings)))
                .then(Commands.m_82127_("processor")
                        .then(Commands.m_82127_("list").executes(TetraTintCommands::listProcessors)))
                .then(Commands.m_82127_("reload").executes(TetraTintCommands::reload)));
    }

    private static int getHeldRule(CommandContext<CommandSourceStack> context)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = context.getSource().m_81375_();
        ItemStack stack = player.m_21120_(InteractionHand.MAIN_HAND);
        if (stack.m_41619_()) {
            return fail(context, "主手没有物品");
        }
        String rule = TetraTintAPI.getStackRuleId(stack);
        if (rule == null) {
            return fail(context, "当前物品没有固定调色规则值");
        }
        return success(context, "当前物品调色规则：" + rule);
    }

    private static int setHeldRule(CommandContext<CommandSourceStack> context)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        String ruleId = StringArgumentType.getString(context, "rule").toLowerCase(Locale.ROOT);
        if (PaletteRuleManager.get().getRuleById(ruleId) == null) {
            return fail(context, "调色规则不存在：" + ruleId);
        }
        ServerPlayer player = context.getSource().m_81375_();
        ItemStack stack = player.m_21120_(InteractionHand.MAIN_HAND);
        if (stack.m_41619_()) {
            return fail(context, "主手没有物品");
        }
        TetraTintAPI.setStackRuleId(stack, ruleId);
        player.m_21008_(InteractionHand.MAIN_HAND, stack);
        player.f_36096_.m_150443_();
        return success(context, "已将主手物品的调色规则设为 " + ruleId);
    }

    private static int clearHeldRule(CommandContext<CommandSourceStack> context)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = context.getSource().m_81375_();
        ItemStack stack = player.m_21120_(InteractionHand.MAIN_HAND);
        if (stack.m_41619_()) {
            return fail(context, "主手没有物品");
        }
        TetraTintAPI.clearStackRuleId(stack);
        player.m_21008_(InteractionHand.MAIN_HAND, stack);
        player.f_36096_.m_150443_();
        return success(context, "已清除主手物品的固定调色规则");
    }

    private static int setBinding(CommandContext<CommandSourceStack> context) {
        ResourceLocation itemId;
        try {
            itemId = new ResourceLocation(StringArgumentType.getString(context, "item"));
        } catch (RuntimeException exception) {
            return fail(context, "物品 ID 无效");
        }
        if (!ForgeRegistries.ITEMS.containsKey(itemId)) {
            return fail(context, "物品不存在：" + itemId);
        }
        String ruleId = StringArgumentType.getString(context, "rule").toLowerCase(Locale.ROOT);
        if (PaletteRuleManager.get().getRuleById(ruleId) == null) {
            return fail(context, "调色规则不存在：" + ruleId);
        }
        TetraTintAPI.saveItemBinding(itemId, ruleId);
        TetraTintAPI.refresh();
        return success(context, "已保存物品绑定：" + itemId + " -> " + ruleId);
    }

    private static int clearBinding(CommandContext<CommandSourceStack> context) {
        ResourceLocation itemId;
        try {
            itemId = new ResourceLocation(StringArgumentType.getString(context, "item"));
        } catch (RuntimeException exception) {
            return fail(context, "物品 ID 无效");
        }
        TetraTintAPI.removeSavedItemBinding(itemId);
        TetraTintAPI.refresh();
        return success(context, "已清除物品绑定：" + itemId);
    }

    private static int listBindings(CommandContext<CommandSourceStack> context) {
        var bindings = com.palettetint.config.ItemRuleAssignments.get().getExactBindings();
        if (bindings.isEmpty()) {
            return success(context, "没有已保存的精确物品绑定");
        }
        StringBuilder builder = new StringBuilder("精确物品绑定：");
        int count = 0;
        for (var entry : bindings.entrySet()) {
            if (count++ >= 20) {
                builder.append("……");
                break;
            }
            builder.append('\n').append(entry.getKey()).append(" -> ").append(entry.getValue());
        }
        return success(context, builder.toString());
    }

    private static int listProcessors(CommandContext<CommandSourceStack> context) {
        return success(context, "可用模板预处理："
                + String.join(", ", TetraTintAPI.getTemplateProcessorIds()));
    }

    private static int reload(CommandContext<CommandSourceStack> context) {
        TetraTintAPI.refresh();
        return success(context, "已重载 palette_tint 配置、规则、预处理和缓存");
    }

    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggestRules(
            com.mojang.brigadier.suggestion.SuggestionsBuilder builder) {
        String remaining = builder.getRemaining().toLowerCase(Locale.ROOT);
        for (PaletteRule rule : PaletteRuleManager.get().getAllRules()) {
            if (rule.id.toLowerCase(Locale.ROOT).startsWith(remaining)) {
                builder.suggest(rule.id);
            }
        }
        return builder.buildFuture();
    }

    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggestItems(
            com.mojang.brigadier.suggestion.SuggestionsBuilder builder) {
        String remaining = builder.getRemaining().toLowerCase(Locale.ROOT);
        for (ResourceLocation id : ForgeRegistries.ITEMS.getKeys()) {
            String value = id.toString();
            if (value.startsWith(remaining)) {
                builder.suggest(value);
            }
        }
        return builder.buildFuture();
    }

    private static int success(CommandContext<CommandSourceStack> context, String message) {
        context.getSource().m_288197_(
                () -> Component.m_237115_("[tetra_tint] " + message), true);
        return 1;
    }

    private static int fail(CommandContext<CommandSourceStack> context, String message) {
        context.getSource().m_81352_(Component.m_237115_("[tetra_tint] " + message));
        return 0;
    }
}
