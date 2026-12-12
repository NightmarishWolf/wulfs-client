package wulfsclient.core;

import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import mindustry.content.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.world.*;
import mindustry.world.blocks.defense.turrets.*;
import mindustry.world.blocks.defense.turrets.Turret.*;

import java.util.*;

import static mindustry.Vars.*;

/** Client-side A* for the player's own unit: works in multiplayer (where the game's pathfinder threads don't run),
 * knows ground / legs / naval / flying units, and treats enemy turret ranges that can hit you as expensive. */
public class WcPath{
    static final int[] dx = {1, -1, 0, 0, 1, 1, -1, -1}, dy = {0, 0, 1, -1, 1, -1, 1, -1};
    public static int maxExpand = 400_000;

    /** Returns tile positions (packed) from start to goal, or null when there's no way there. Stops within {@code reach} tiles of the goal. */
    public static @Nullable IntSeq find(Unit unit, int sx, int sy, int gx, int gy, float reach){
        int w = world.width(), h = world.height();
        if(!in(sx, sy) || !in(gx, gy)) return null;
        int size = w * h;

        float[] danger = dangerField(unit);
        float[] g = new float[size];
        Arrays.fill(g, Float.MAX_VALUE);
        int[] parent = new int[size];
        boolean[] closed = new boolean[size];

        //binary heap of (f, pos)
        PQ open = new PQ(1024);
        int start = sx + sy * w;
        g[start] = 0;
        parent[start] = -1;
        open.add(start, heuristic(sx, sy, gx, gy));
        int expanded = 0, best = start;
        float bestH = heuristic(sx, sy, gx, gy);
        int clear = clearance(unit);

        while(open.size > 0){
            int cur = open.poll();
            if(closed[cur]) continue;
            closed[cur] = true;
            int cx = cur % w, cy = cur / w;
            float hh = heuristic(cx, cy, gx, gy);
            if(hh < bestH){ bestH = hh; best = cur; }
            if(Mathf.dst(cx, cy, gx, gy) <= reach) return trace(parent, cur);
            if(++expanded > maxExpand) break;

            for(int d = 0; d < 8; d++){
                int nx = cx + dx[d], ny = cy + dy[d];
                if(!in(nx, ny)) continue;
                int np = nx + ny * w;
                if(closed[np]) continue;
                float cost = cost(unit, nx, ny, clear);
                if(cost < 0) continue;
                //no corner cutting
                if(d >= 4 && (cost(unit, cx + dx[d], cy, clear) < 0 || cost(unit, cx, cy + dy[d], clear) < 0)) continue;
                float ng = g[cur] + (d >= 4 ? 1.4142f : 1f) * (cost + danger[np]);
                if(ng < g[np]){
                    g[np] = ng;
                    parent[np] = cur;
                    open.add(np, ng + heuristic(nx, ny, gx, gy));
                }
            }
        }
        //unreachable: get as close as possible
        return best == start ? null : trace(parent, best);
    }

    static IntSeq trace(int[] parent, int end){
        IntSeq out = new IntSeq();
        for(int p = end; p != -1; p = parent[p]) out.add(p);
        out.reverse();
        return out;
    }

    static boolean in(int x, int y){
        return x >= 0 && y >= 0 && x < world.width() && y < world.height();
    }

    static float heuristic(int x, int y, int gx, int gy){
        int ax = Math.abs(x - gx), ay = Math.abs(y - gy);
        return Math.max(ax, ay) + 0.4142f * Math.min(ax, ay);
    }

    static int clearance(Unit unit){
        if(unit.type.flying) return 0;
        return Math.max(0, (int)Math.ceil(unit.hitSize / tilesize / 2f - 0.75f));
    }

    /** Cost to step on a tile, or -1 when the unit can't stand there. */
    public static float cost(Unit unit, int x, int y, int clear){
        if(unit.type.flying) return 1f;
        float total = 0f;
        for(int ox = -clear; ox <= clear; ox++){
            for(int oy = -clear; oy <= clear; oy++){
                Tile t = world.tile(x + ox, y + oy);
                if(t == null) return -1;
                float c = tileCost(unit, t);
                if(c < 0) return -1;
                total = Math.max(total, c);
            }
        }
        return total;
    }

    static float tileCost(Unit unit, Tile t){
        if(unit.type.naval){
            return t.floor().isLiquid && !t.solid() ? 1f : -1f;
        }
        if(unit.type.allowLegStep){
            return t.legSolid() ? -1f : t.floor().isDeep() ? 3f : 1f;
        }
        //ground (mechs can boost over things, but walking is preferred)
        boolean passable = !t.solid() || (t.build != null && t.build.team == unit.team && t.block().teamPassable);
        if(!passable) return unit.type.canBoost ? 12f : -1f;
        if(t.floor().isDeep()) return unit.type.canBoost ? 6f : -1f;
        return 1f + (t.floor().damageTaken > 0 ? 20f : 0f);
    }

    /** Extra cost for tiles inside enemy turrets that can hit this unit. */
    static float[] dangerField(Unit unit){
        int w = world.width();
        float[] out = new float[w * world.height()];
        boolean air = unit.type.flying;
        for(Teams.TeamData data : state.teams.present){
            if(data.team == unit.team) continue;
            for(Building b : data.buildings){
                if(!(b instanceof TurretBuild t) || !(b.block instanceof Turret turret)) continue;
                if(air ? !turret.targetAir : !turret.targetGround) continue;
                int r = (int)(t.range() / tilesize) + 1, bx = b.tileX(), by = b.tileY();
                for(int x = -r; x <= r; x++){
                    for(int y = -r; y <= r; y++){
                        if(x * x + y * y > r * r || !in(bx + x, by + y)) continue;
                        out[bx + x + (by + y) * w] += 25f;
                    }
                }
            }
        }
        return out;
    }

    /** Whether a straight walk between two tiles stays on passable ground (used to skip waypoints). */
    public static boolean clearLine(Unit unit, int x1, int y1, int x2, int y2){
        if(unit.type.flying) return true;
        int clear = clearance(unit);
        boolean[] ok = {true};
        Bresenham2.line(x1, y1, x2, y2, (x, y) -> {
            if(ok[0] && cost(unit, x, y, clear) < 0) ok[0] = false;
        });
        return ok[0];
    }

    /** Minimal binary min-heap of ints keyed by float. */
    static class PQ{
        int[] items; float[] keys; int size;
        PQ(int cap){ items = new int[cap]; keys = new float[cap]; }

        void add(int item, float key){
            if(size == items.length){ items = Arrays.copyOf(items, size * 2); keys = Arrays.copyOf(keys, size * 2); }
            int i = size++;
            while(i > 0){
                int p = (i - 1) >> 1;
                if(keys[p] <= key) break;
                items[i] = items[p]; keys[i] = keys[p]; i = p;
            }
            items[i] = item; keys[i] = key;
        }

        int poll(){
            int top = items[0];
            int last = items[--size]; float lk = keys[size];
            int i = 0;
            while(true){
                int l = i * 2 + 1;
                if(l >= size) break;
                int c = l + 1 < size && keys[l + 1] < keys[l] ? l + 1 : l;
                if(keys[c] >= lk) break;
                items[i] = items[c]; keys[i] = keys[c]; i = c;
            }
            items[i] = last; keys[i] = lk;
            return top;
        }
    }
}
