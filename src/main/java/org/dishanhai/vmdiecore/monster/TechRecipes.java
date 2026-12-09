package org.dishanhai.vmdiecore.monster;

import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

/**
 * Recipe-to-race technology table.
 *
 * The table is empty on a fresh server and is filled by KubeJS scripts through
 * {@code VMDieTechnology.addRecipe(race, recipeId)} (see {@code compat/kubejs/TechnologyBinding}).
 * Only crafting is gated: owning the recipe's product never restricts its use.
 */
public final class TechRecipes {
    private static final Map<Race,Set<ResourceLocation>> BY_RACE=new EnumMap<>(Race.class);
    private TechRecipes(){}

    public static void add(Race race,ResourceLocation recipe){
        BY_RACE.computeIfAbsent(race,k->new LinkedHashSet<>()).add(recipe);
    }
    public static boolean remove(Race race,ResourceLocation recipe){
        Set<ResourceLocation> set=BY_RACE.get(race);
        return set!=null && set.remove(recipe);
    }
    public static void clear(Race race){BY_RACE.remove(race);}
    public static void clearAll(){BY_RACE.clear();}
    public static Set<ResourceLocation> of(Race race){
        Set<ResourceLocation> set=BY_RACE.get(race);
        return set==null?Collections.emptySet():Collections.unmodifiableSet(set);
    }
    /** Race that owns a recipe id, or {@code null} when the recipe is ungated. */
    public static Race raceOf(ResourceLocation recipe){
        for(var entry:BY_RACE.entrySet())if(entry.getValue().contains(recipe))return entry.getKey();
        return null;
    }
}
