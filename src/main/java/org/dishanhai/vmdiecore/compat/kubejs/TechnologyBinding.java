package org.dishanhai.vmdiecore.compat.kubejs;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import org.dishanhai.vmdiecore.monster.Race;
import org.dishanhai.vmdiecore.monster.TechRecipes;

/** Server-side queries and the technology recipe table used by KubeJS scripts. */
public final class TechnologyBinding {
    private TechnologyBinding() {}

    public static String getRace(Player player) {
        Race race = Race.of(player);
        return race == null ? "" : race.id();
    }

    public static boolean hasTech(Player player, String technology) {
        Race race = raceArgument(technology);
        return Race.hasTech(player, race);
    }

    /**
     * Gate a crafting recipe behind a race, e.g. {@code VMDieTechnology.addRecipe("zombie", "minecraft:golden_apple")}.
     * Only recipes that appear in this table are restricted; an empty table means no technology gating at all.
     */
    public static void addRecipe(String technology, String recipeId) {
        TechRecipes.add(raceArgument(technology), idArgument(recipeId));
    }

    /** Remove a single recipe from a race. Returns true when the recipe was listed. */
    public static boolean removeRecipe(String technology, String recipeId) {
        return TechRecipes.remove(raceArgument(technology), idArgument(recipeId));
    }

    /** Drop every recipe listed for a race, so a reloading script can rebuild the table. */
    public static void clearRecipes(String technology) {
        TechRecipes.clear(raceArgument(technology));
    }

    /** Recipe ids currently gated behind a race, sorted for stable script output. */
    public static List<String> getRecipes(String technology) {
        List<String> out = new ArrayList<>();
        for (ResourceLocation id : TechRecipes.of(raceArgument(technology))) out.add(id.toString());
        out.sort(String::compareTo);
        return out;
    }

    private static Race raceArgument(String technology) {
        Race race = Race.parse(technology);
        if (race == null || race == Race.VESPERIS) {
            throw new IllegalArgumentException("Technology must be zombie, skeleton, enderman or arthropod: " + technology);
        }
        return race;
    }

    private static ResourceLocation idArgument(String recipeId) {
        ResourceLocation id = ResourceLocation.tryParse(recipeId);
        if (id == null) throw new IllegalArgumentException("Not a valid recipe id: " + recipeId);
        return id;
    }
}
