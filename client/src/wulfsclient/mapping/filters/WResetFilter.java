package wulfsclient.mapping.filters;

import mindustry.content.*;
import mindustry.maps.filters.*;
import mindustry.world.*;

/** Blank slate: one floor everywhere, natural walls and ores removed. Cores, buildings and spawns stay. */
public class WResetFilter extends WFilter{
    public Block floor = Blocks.stone;
    public boolean walls = true, ores = true;

    @Override
    public FilterOption[] options(){
        return new FilterOption[]{
            Opt.block("floor", () -> floor, b -> floor = b, Opt.floorsOpt),
            Opt.toggle("w-clearwallsall", () -> walls, b -> walls = b),
            Opt.toggle("w-clearoresall", () -> ores, b -> ores = b)
        };
    }

    @Override
    protected void applyTile(GenerateInput in){
        if(floor != Blocks.air) in.floor = floor;
        if(walls && !in.block.synthetic()){
            in.block = Blocks.air;
            in.packedData = 0;
        }
        if(ores && in.overlay != Blocks.spawn) in.overlay = Blocks.air;
    }

    @Override
    public char icon(){
        return mindustry.gen.Iconc.trash;
    }
}
