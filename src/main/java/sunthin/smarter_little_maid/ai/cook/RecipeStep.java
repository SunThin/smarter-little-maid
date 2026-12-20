package sunthin.smarter_little_maid.ai.cook;

import net.minecraft.resources.ResourceLocation;

/** 一步烹饪：用哪个能力(capabilityId) + 哪个配方(recipeId)。 */
public record RecipeStep(ResourceLocation capabilityId, ResourceLocation recipeId) {
}
