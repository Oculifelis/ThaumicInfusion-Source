package com.thaumaturgicinfusion.compat;

import com.thaumaturgicinfusion.TIRegistry;
import com.thaumaturgicinfusion.ThaumaturgicInfusion;
import com.thaumaturgicinfusion.effect.AspectEffect;
import com.thaumaturgicinfusion.world.Infusion;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.category.AbstractRecipeCategory;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * JEI: an Aspect Effects category saying what each infusable effect does once it is in a block (the sigil the
 * infusion recipe makes, its essentia cost and the original effect text), plus information pages for the sigil, the
 * core and the essentia blocks. The infusion and arcane recipes themselves are Thaumaturge's types, which its plugin
 * shows. Effects come from the synced aspect_effect registry, so datapack effects appear too. Loaded only with JEI.
 */
@JeiPlugin
public final class TIJeiPlugin implements IModPlugin {
    record Effect(ResourceLocation id, AspectEffect effect) {
    }

    static final RecipeType<Effect> ASPECT_EFFECTS = new RecipeType<>(ThaumaturgicInfusion.id("aspect_effects"), Effect.class);
    // Mirrors tools/gen_data.py: each infusion recipe takes the cost times 8, plus 4 Praecantatio.
    private static final int ESSENTIA_PER_COST = 8;
    private static final int PRAECANTATIO = 4;
    private static final String[] INFO = {"infusion_sigil", "infusion_core", "essentia_block", "essentia_bricks", "essentia_chiseled"};

    @Override
    public ResourceLocation getPluginUid() {
        return ThaumaturgicInfusion.id("jei");
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        registration.addRecipeCategories(new EffectCategory(registration.getJeiHelpers().getGuiHelper()));
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalyst(new ItemStack(TIRegistry.INFUSION_CORE_ITEM.get()), ASPECT_EFFECTS);
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        List<Effect> effects = new ArrayList<>();
        var level = Minecraft.getInstance().level;
        if (level != null) {
            level.registryAccess().registry(TIRegistry.ASPECT_EFFECT_KEY).ifPresent(l -> l.holders()
                    .forEach(h -> effects.add(new Effect(h.key().location(), h.value()))));
        }
        effects.sort((a, b) -> a.id().compareTo(b.id()));
        registration.addRecipes(ASPECT_EFFECTS, effects);
        for (String name : INFO) {
            BuiltInRegistries.ITEM.getOptional(ThaumaturgicInfusion.id(name)).ifPresent(item ->
                    registration.addIngredientInfo(item, Component.translatable("jei.thaumaturgicinfusion.info." + name)));
        }
    }

    /** Total essentia of the shipped recipe. An effect made from Praecantatio itself takes only the flat amount. */
    private static int essentia(AspectEffect effect) {
        return effect.aspect().getPath().equals("praecantatio") ? PRAECANTATIO : effect.cost() * ESSENTIA_PER_COST + PRAECANTATIO;
    }

    private static final class EffectCategory extends AbstractRecipeCategory<Effect> {
        EffectCategory(IGuiHelper gui) {
            super(ASPECT_EFFECTS, Component.translatable("jei.thaumaturgicinfusion.aspect_effects"),
                    gui.createDrawableItemLike(TIRegistry.INFUSION_SIGIL.get()), 160, 74);
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, Effect recipe, IFocusGroup focuses) {
            ItemStack sigil = new ItemStack(TIRegistry.INFUSION_SIGIL.get());
            sigil.set(TIRegistry.INFUSION.get(), new Infusion(List.of(recipe.id())));
            builder.addSlot(mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT, 1, 1).addItemStack(sigil);
        }

        @Override
        public void createRecipeExtras(IRecipeExtrasBuilder builder, Effect recipe, IFocusGroup focuses) {
            ResourceLocation id = recipe.id();
            builder.addText(Component.translatable("aspect_effect." + id.getNamespace() + "." + id.getPath()), 136, 10)
                    .setPosition(24, 2).setColor(0xFF404040);
            builder.addText(Component.translatable("jei.thaumaturgicinfusion.cost", essentia(recipe.effect())), 136, 10)
                    .setPosition(24, 12).setColor(0xFF707070);
            builder.addText(Component.translatableWithFallback("jei." + id.getNamespace() + ".effect." + id.getPath(), ""), 160, 50)
                    .setPosition(0, 24).setColor(0xFF404040);
        }
    }
}
