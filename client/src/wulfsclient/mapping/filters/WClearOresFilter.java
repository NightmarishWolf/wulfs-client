package wulfsclient.mapping.filters;

import mindustry.content.*;
import mindustry.maps.filters.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;

/** Removes ores. Keeps spawns and floors drawn under liquids. */
public class WClearOresFilter extends WFilter{
    public boolean wallOres = true;
    public Block only = Blocks.air;

    @Override
    public FilterOption[] options(){
        return new FilterOption[]{
            Opt.block("w-onlyore", () -> only, b -> only = b, Opt.oresOpt),
            Opt.toggle("w-wallores", () -> wallOres, b -> wallOres = b)
        };
    }

    @Override
    protected void applyTile(GenerateInput in){
        Block o = in.overlay;
        if(o == Blocks.air || o == Blocks.spawn) return;
        if(only != Blocks.air && o != only) return;
        boolean ore = o instanceof OreBlock || (o instanceof OverlayFloor of && (of.itemDrop != null || of.wallOre));
        if(!ore) return;
        if(!wallOres && o.asFloor().wallOre) return;
        in.overlay = Blocks.air;
    }

    @Override
    public char icon(){
        return mindustry.gen.Iconc.cancel;
    }
}
