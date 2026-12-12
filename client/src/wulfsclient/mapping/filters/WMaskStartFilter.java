package wulfsclient.mapping.filters;

import arc.struct.*;
import mindustry.maps.filters.*;
import mindustry.world.*;

/**
 * Remembers the map as it is at this point in the filter list. A later "Mask end" with the same slot puts the
 * remembered tiles back wherever its mask says no, so every filter in between (vanilla ones too) only changes
 * the masked area.
 */
public class WMaskStartFilter extends WFilter{
    public int slot = 1;

    /** slot -> [floor ids, block ids, overlay ids] */
    static final IntMap<short[][]> snapshots = new IntMap<>();

    @Override
    public FilterOption[] options(){
        return new FilterOption[]{
            Opt.islider("w-slot", () -> slot, i -> slot = i, 1, 4)
        };
    }

    @Override
    protected boolean global(){
        return true;
    }

    @Override
    protected void prepare(GenerateInput in){
        short[][] s = new short[4][W * H];
        for(int y = 0; y < H; y++){
            for(int x = 0; x < W; x++){
                Tile t = in.tile(x, y);
                int i = x + y * W;
                s[0][i] = t.floor().id;
                s[1][i] = t.block().id;
                s[2][i] = t.overlay().id;
                s[3][i] = t.data;
            }
        }
        synchronized(snapshots){
            snapshots.put(slot, s);
        }
    }

    static short[][] get(int slot, int w, int h){
        synchronized(snapshots){
            short[][] s = snapshots.get(slot);
            return s != null && s[0].length == w * h ? s : null;
        }
    }

    @Override
    public char icon(){
        return mindustry.gen.Iconc.layers;
    }
}
