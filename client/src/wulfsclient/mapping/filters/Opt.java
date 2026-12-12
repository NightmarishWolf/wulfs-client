package wulfsclient.mapping.filters;

import arc.*;
import arc.func.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import mindustry.content.*;
import mindustry.gen.*;
import mindustry.maps.filters.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import mindustry.world.*;

import static mindustry.Vars.*;

/** Filter options in the same style as vanilla's (vanilla's own option classes are package-private). */
public class Opt{

    public static FilterOption slider(String name, Floatp get, Floatc set, float min, float max){
        return slider(name, get, set, min, max, 0.00001f);
    }

    public static FilterOption slider(String name, Floatp get, Floatc set, float min, float max, float step){
        return new FilterOption(){
            @Override
            public void build(Table table){
                Table t = new Table().marginLeft(11f).marginRight(11f);
                t.add(label(name)).growX().wrap().style(Styles.outlineLabel);
                t.label(() -> Strings.autoFixed(get.get(), 2)).style(Styles.outlineLabel).right().labelAlign(Align.right).padLeft(6);
                t.touchable = Touchable.disabled;

                Slider slider = new Slider(min, max, step, false);
                slider.moved(set);
                slider.setValue(get.get());
                slider.released(changed);
                table.stack(slider, t).colspan(2).pad(3).growX().row();
            }
        };
    }

    /** Integer slider (step 1). */
    public static FilterOption islider(String name, Intp get, Intc set, int min, int max){
        return slider(name, () -> get.get(), f -> set.get((int)f), min, max, 1f);
    }

    public static FilterOption block(String name, Prov<Block> get, Cons<Block> set, Boolf<Block> filter){
        return new FilterOption(){
            @Override
            public void build(Table table){
                table.button(b -> b.image(Icon.none.getRegion()).update(i -> ((TextureRegionDrawable)i.getDrawable())
                    .setRegion(get.get() == null || get.get() == Blocks.air ? Icon.none.getRegion() : get.get().uiIcon)).size(iconSmall), () -> {
                    BaseDialog dialog = new BaseDialog(label(name));
                    dialog.cont.pane(t -> {
                        int i = 0;
                        for(Block block : content.blocks()){
                            if(!filter.get(block)) continue;
                            t.image(block == Blocks.air ? Icon.none.getRegion() : block.uiIcon).size(iconMed).pad(3)
                                .tooltip(block == Blocks.air ? "@none" : block.localizedName).get().clicked(() -> {
                                set.get(block);
                                dialog.hide();
                                changed.run();
                            });
                            if(++i % 10 == 0) t.row();
                        }
                        dialog.setFillParent(i > 100);
                    }).scrollX(false);
                    dialog.addCloseButton();
                    dialog.show();
                }).pad(4).margin(12f);
                table.add(label(name));
            }
        };
    }

    public static FilterOption toggle(String name, Boolp get, Boolc set){
        return new FilterOption(){
            @Override
            public void build(Table table){
                table.row();
                CheckBox check = table.check(label(name), set).width(250f).left().padBottom(5).padTop(5).colspan(2).get();
                check.getLabel().setWrap(true);
                check.getLabelCell().growX().left();
                check.setChecked(get.get());
                check.changed(changed);
            }
        };
    }

    /** A row of buttons that cycles through named choices. */
    public static FilterOption choice(String name, Intp get, Intc set, String... choices){
        return new FilterOption(){
            @Override
            public void build(Table table){
                table.row();
                table.button(b -> b.label(() -> label(name) + ": " + label(choices[Math.min(get.get(), choices.length - 1)])).wrap().growX(), Styles.flatBordert, () -> {
                    set.get((get.get() + 1) % choices.length);
                    changed.run();
                }).growX().height(44f).pad(3).colspan(2);
            }
        };
    }

    /** Seed controls shared by all Wülfs filters: a seed slider and a lock so "Randomize" leaves it alone. */
    public static FilterOption[] seed(GenerateFilter f, Boolp locked, Boolc lock){
        return new FilterOption[]{
            slider("w-seed", () -> f.seed % 10000, v -> f.seed = (int)v, 0, 9999, 1f),
            toggle("w-lockseed", locked, lock)
        };
    }

    public static String label(String name){
        String key = "filter.option." + name;
        return Core.bundle.has(key) ? Core.bundle.get(key) : name;
    }

    public static final Boolf<Block> floors = FilterOption.floorsOnly, floorsOpt = FilterOption.floorsOptional,
        walls = FilterOption.wallsOnly, wallsOpt = FilterOption.wallsOptional, ores = FilterOption.oresOnly,
        any = FilterOption.anyOptional;
    public static final Boolf<Block> oresOpt = b -> b == Blocks.air || FilterOption.oresOnly.get(b);
    public static final Boolf<Block> oresAndWallOres = b -> b == Blocks.air || (b instanceof mindustry.world.blocks.environment.OverlayFloor && !headless && Core.atlas.isFound(b.fullIcon));
}
