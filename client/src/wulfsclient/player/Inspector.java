package wulfsclient.player;

import arc.*;
import arc.graphics.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.ctype.*;
import mindustry.gen.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import mindustry.world.*;
import wulfsclient.*;
import wulfsclient.core.*;

import java.lang.reflect.*;
import java.util.*;

import static mindustry.Vars.*;
import static wulfsclient.ui.WcPalette.*;

/**
 * Every block, unit, item, liquid and status effect, sorted by mod, with all their fields.
 * Numbers, switches, text and colours can be changed live for this session (single player only),
 * and the changes copied out as Java or hjson to paste into a mod.
 */
public class Inspector extends WcModule{
    static final ContentType[] types = {ContentType.block, ContentType.unit, ContentType.item, ContentType.liquid, ContentType.status, ContentType.weather, ContentType.planet};

    /** Every change made this session: path -> change, in order. */
    static final OrderedMap<String, Edit> edits = new OrderedMap<>();

    BaseDialog dialog;
    ContentType type = ContentType.block;
    String mod = "", search = "", fieldSearch = "";
    Table list, details;
    TextField searchField;

    /** Navigation stack inside the selected content: each entry is (label, object). */
    final Seq<Object[]> stack = new Seq<>();
    @Nullable UnlockableContent selected;

    public Inspector(){ super("inspector"); }

    @Override
    public void load(){
        WulfsClient.action("inspector", Icon.book, WcKeys.inspector, () -> {
            UnlockableContent under = underCursor();
            show(Core.scene.hasMouse() ? null : under);
        });
        WulfsClient.command("inspect", "[name]", WulfsClient.bundle("cmd.inspect"), args -> {
            if(args.length == 0){ show(underCursor()); return; }
            String q = String.join("-", args).toLowerCase(Locale.ROOT);
            for(ContentType t : types){
                for(Content c : content.getBy(t)){
                    if(c instanceof UnlockableContent u && (u.name.equals(q) || u.name.endsWith("-" + q) || u.localizedName.equalsIgnoreCase(String.join(" ", args)))){
                        show(u);
                        return;
                    }
                }
            }
            WulfsClient.say("[scarlet]" + WulfsClient.bundle("inspect.notfound"));
        });
    }

    static @Nullable UnlockableContent underCursor(){
        if(!state.isGame()) return null;
        float x = wulfsclient.core.WcCursor.x(), y = wulfsclient.core.WcCursor.y();
        Unit u = mindustry.entities.Units.closestOverlap(null, x, y, 4f, e -> true);
        if(u != null) return u.type;
        Tile t = world.tileWorld(x, y);
        if(t == null) return null;
        if(t.build != null) return t.block();
        if(t.overlay() != mindustry.content.Blocks.air) return t.overlay();
        return t.floor();
    }

    void build(){
        dialog = new BaseDialog(WulfsClient.bundle("action.inspector"));
        dialog.addCloseButton();
        dialog.buttons.button(WulfsClient.bundle("inspect.copyjava"), Icon.copy, () -> copy(true)).size(210f, 64f);
        dialog.buttons.button(WulfsClient.bundle("inspect.copyhjson"), Icon.copy, () -> copy(false)).size(210f, 64f);
        dialog.buttons.button(WulfsClient.bundle("inspect.export"), Icon.save, this::export).size(210f, 64f);
        dialog.buttons.button(WulfsClient.bundle("inspect.resetall"), Icon.undo, () -> { resetAll(); rebuildDetails(); }).size(210f, 64f);

        dialog.cont.table(left -> {
            left.top();
            left.table(tabs -> {
                tabs.defaults().height(40f).growX().pad(1f);
                int i = 0;
                for(ContentType t : types){
                    tabs.button(Core.bundle.get("content." + t.name() + ".name", Strings.capitalize(t.name())), flatText, () -> { type = t; rebuildList(); })
                        .update(b -> b.setStyle(type == t ? flatTextOn : flatText));
                    if(++i % 4 == 0) tabs.row();
                }
            }).growX().row();
            left.table(f -> {
                f.button(b -> b.label(() -> mod.isEmpty() ? WulfsClient.bundle("inspect.allmods") : modName(mod)).growX(), flatText, this::cycleMod).growX().height(40f).padRight(4f);
                f.image(Icon.zoom).padRight(4f);
                searchField = f.field("", v -> { search = v.toLowerCase(Locale.ROOT); rebuildList(); }).width(150f).get();
                searchField.setMessageText(WulfsClient.bundle("search"));
            }).growX().padTop(4f).row();
            left.pane(Styles.smallPane, l -> list = l).grow().padTop(4f);
        }).width(440f).growY().top().padRight(8f);

        dialog.cont.table(panel, r -> r.pane(Styles.smallPane, d -> details = d).grow()).grow();
    }

    void show(@Nullable UnlockableContent content){
        if(dialog == null) build();
        if(content != null){
            type = content.getContentType();
            mod = "";
            select(content);
        }
        rebuildList();
        if(content == null) rebuildDetails();
        dialog.show();
    }

    static String modKey(Content c){
        return c.minfo.mod == null ? "vanilla" : c.minfo.mod.name;
    }

    static String modName(String key){
        if(key.equals("vanilla")) return "Mindustry";
        var m = mods.getMod(key);
        return m == null ? key : Strings.stripColors(m.meta.displayName);
    }

    void cycleMod(){
        OrderedSet<String> keys = new OrderedSet<>();
        keys.add("");
        for(Content c : content.getBy(type)) keys.add(modKey(c));
        Seq<String> all = keys.toSeq();
        mod = all.get((all.indexOf(mod) + 1) % all.size);
        rebuildList();
    }

    void rebuildList(){
        if(list == null) return;
        list.clear();
        list.top().left();
        int shown = 0;
        for(Content c : content.getBy(type)){
            if(!(c instanceof UnlockableContent u)) continue;
            if(!mod.isEmpty() && !modKey(c).equals(mod)) continue;
            if(!search.isEmpty() && !u.name.toLowerCase(Locale.ROOT).contains(search) && !u.localizedName.toLowerCase(Locale.ROOT).contains(search)) continue;
            list.button(b -> {
                b.left();
                if(u.uiIcon != null && u.uiIcon.found()) b.image(u.uiIcon).size(28f).padRight(8f);
                else b.add().size(28f).padRight(8f);
                b.add(u.localizedName + (edited(u) ? " [wcwarn]*" : "")).left().growX().ellipsis(true);
                b.add("[gray]" + modName(modKey(u))).padLeft(6f);
            }, flatText, () -> select(u)).update(b -> b.setStyle(selected == u ? flatTextOn : flatText)).growX().height(42f).pad(1f).row();
            shown++;
        }
        if(shown == 0) list.add("[lightgray]" + WulfsClient.bundle("inspect.empty")).pad(10f);
    }

    void select(UnlockableContent c){
        selected = c;
        fieldSearch = "";
        stack.clear();
        stack.add(new Object[]{c.name, c});
        rebuildDetails();
    }

    String path(){
        StringBuilder b = new StringBuilder();
        for(int i = 1; i < stack.size; i++){
            String s = (String)stack.get(i)[0];
            if(b.length() > 0 && !s.startsWith(".get(")) b.append('.');
            b.append(s);
        }
        return b.toString();
    }

    void rebuildDetails(){
        if(details == null) return;
        details.clear();
        details.top().left().margin(8f);
        if(selected == null){
            details.add("[lightgray]" + WulfsClient.bundle("inspect.pick")).wrap().width(500f);
            return;
        }
        UnlockableContent c = selected;
        Object target = stack.peek()[1];
        boolean canEdit = !net.client();

        details.table(h -> {
            h.left();
            if(c.uiIcon != null && c.uiIcon.found()) h.image(c.uiIcon).size(48f).padRight(10f);
            h.table(n -> {
                n.left();
                n.add("[wcaccent]" + c.localizedName).left().row();
                n.add("[lightgray]" + c.name + "  ·  " + className(c) + "  ·  " + modName(modKey(c))).left();
            }).growX();
            h.button(Icon.info, Styles.clearNonei, () -> ui.content.show(c)).size(44f).tooltip(WulfsClient.bundle("inspect.database"));
        }).growX().row();

        //breadcrumb + field filter
        details.table(b -> {
            b.left();
            b.image(Icon.zoom).padRight(4f);
            TextField ff = b.field(fieldSearch, v -> { fieldSearch = v.toLowerCase(Locale.ROOT); rebuildFields(); }).width(220f).get();
            ff.setMessageText(WulfsClient.bundle("inspect.filter"));
        }).left().padTop(6f).row();
        if(stack.size > 1) details.table(b -> {
            b.left();
            for(int i = 0; i < stack.size; i++){
                int idx = i;
                String label = i == 0 ? c.name : ((String)stack.get(i)[0]).replaceAll("^\\.get\\((\\d+)\\)$", "[$1]");
                b.button(label, flatText, () -> { stack.truncate(idx + 1); fieldSearch = ""; rebuildDetails(); }).height(32f).pad(1f).disabled(i == stack.size - 1);
                if(i < stack.size - 1) b.add("[gray]>").pad(0f, 4f, 0f, 4f);
            }
        }).left().padTop(6f).row();

        if(!canEdit) details.add("[lightgray]" + WulfsClient.bundle("inspect.readonly")).left().wrap().width(560f).padTop(4f).row();

        details.table(f -> fieldTable = f).growX().padTop(6f);
        rebuildFields();
    }

    Table fieldTable;

    void rebuildFields(){
        if(fieldTable == null || selected == null) return;
        Object target = stack.peek()[1];
        boolean canEdit = !net.client();
        Table f = fieldTable;
        f.clear();
        {
            f.left().defaults().left().pad(2f);
            if(target instanceof Seq<?> seq) listItems(f, seq.toArray());
            else if(target != null && target.getClass().isArray()) listItems(f, toArray(target));
            else if(target instanceof ObjectMap<?, ?> map){
                for(var e : map.entries()) row(f, String.valueOf(e.key instanceof UnlockableContent u ? u.name : e.key), e.value, null, null, false);
            }else if(target != null) listFields(f, target, canEdit);
        }
    }

    static String className(Object o){
        Class<?> k = o.getClass();
        while(k.getSimpleName().isEmpty() && k.getSuperclass() != null) k = k.getSuperclass();
        return k.getSimpleName();
    }

    static Object[] toArray(Object array){
        Object[] out = new Object[Array.getLength(array)];
        for(int i = 0; i < out.length; i++) out[i] = Array.get(array, i);
        return out;
    }

    void listItems(Table f, Object[] items){
        if(items.length == 0) f.add("[lightgray]" + WulfsClient.bundle("inspect.emptylist"));
        for(int i = 0; i < items.length; i++){
            Object v = items[i];
            String label = ".get(" + i + ")";
            row(f, "[" + i + "]", v, label, null, false);
        }
    }

    void listFields(Table f, Object target, boolean canEdit){
        Seq<Field> fields = new Seq<>();
        ObjectSet<String> seen = new ObjectSet<>();
        for(Class<?> k = target.getClass(); k != null && k != Object.class; k = k.getSuperclass()){
            for(Field field : k.getDeclaredFields()){
                int m = field.getModifiers();
                if(!Modifier.isPublic(m) || Modifier.isStatic(m) || !seen.add(field.getName())) continue;
                fields.add(field);
            }
        }
        fields.sort(Structs.comps(Structs.comparingInt(Inspector::rank), Structs.comparing(Field::getName)));
        for(Field field : fields){
            if(!fieldSearch.isEmpty() && !field.getName().toLowerCase(Locale.ROOT).contains(fieldSearch)) continue;
            Object v;
            try{ v = field.get(target); }catch(Throwable t){ continue; }
            row(f, field.getName(), v, field.getName(), field, canEdit && !Modifier.isFinal(field.getModifiers()));
        }
    }

    /** Editable fields first, then things you can open, then the rest. */
    static int rank(Field f){
        Class<?> t = f.getType();
        if(t.isPrimitive() || t == String.class || t == Color.class) return 0;
        if(openable(t)) return 1;
        return 2;
    }

    static boolean openable(Class<?> t){
        if(t.isPrimitive() || t == String.class || t.isEnum()) return false;
        if(Seq.class.isAssignableFrom(t) || ObjectMap.class.isAssignableFrom(t)) return true;
        if(t.isArray()) return !t.getComponentType().isPrimitive();
        String n = t.getName();
        return n.startsWith("mindustry.") && !UnlockableContent.class.isAssignableFrom(t) && !n.startsWith("mindustry.gen.");
    }

    void row(Table f, String name, @Nullable Object v, @Nullable String step, @Nullable Field field, boolean editable){
        Object owner = stack.peek()[1];
        f.add(name).color(stoneText).padRight(12f);
        Class<?> t = field != null ? field.getType() : v == null ? Object.class : v.getClass();

        if(field != null && editable && (t == float.class || t == int.class || t == double.class || t == long.class || t == short.class || t == byte.class)){
            TextField tf = f.field(String.valueOf(v), s -> {
                if(!Strings.canParseFloat(s)) return;
                double d = Double.parseDouble(s);
                Object val = t == float.class ? (Object)(float)d : t == int.class ? (Object)(int)d : t == double.class ? (Object)d : t == long.class ? (Object)(long)d : t == short.class ? (Object)(short)d : (Object)(byte)d;
                set(owner, field, val);
            }).width(160f).get();
            tf.setFilter(TextField.TextFieldFilter.floatsOnly);
            mark(f, owner, field);
        }else if(field != null && editable && t == boolean.class){
            f.check("", (Boolean)v, b -> set(owner, field, b)).left();
            mark(f, owner, field);
        }else if(field != null && editable && t == String.class){
            f.field(v == null ? "" : (String)v, s -> set(owner, field, s)).width(260f);
            mark(f, owner, field);
        }else if(field != null && editable && t == Color.class && v != null){
            Color col = (Color)v;
            f.table(ct -> {
                ct.left();
                ct.image(Tex.whiteui).color(col).size(26f).update(i -> i.setColor(col)).padRight(6f);
                ct.field(col.toString(), s -> {
                    if(!s.matches("[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")) return;
                    remember(owner, field, col.cpy());
                    col.set(Color.valueOf(s));
                    note(owner, field, col);
                }).width(130f);
            });
            mark(f, owner, field);
        }else if(v != null && openable(v.getClass()) && step != null){
            String label = summary(v);
            f.button(label + "  [wcaccent]>", flatText, () -> { stack.add(new Object[]{step, v}); fieldSearch = ""; rebuildDetails(); }).height(34f).left();
            f.add();
        }else{
            f.add("[white]" + summary(v)).left().ellipsis(true).maxWidth(420f);
            f.add();
        }
        f.row();
    }

    static String summary(@Nullable Object v){
        if(v == null) return "[gray]null";
        if(v instanceof UnlockableContent u) return u.localizedName + " [gray](" + u.name + ")";
        if(v instanceof Seq<?> s) return "Seq [gray](" + s.size + ")";
        if(v instanceof ObjectMap<?, ?> m) return "Map [gray](" + m.size + ")";
        if(v.getClass().isArray()) return v.getClass().getComponentType().getSimpleName() + "[] [gray](" + Array.getLength(v) + ")";
        if(v instanceof Float fl) return Strings.autoFixed(fl, 4);
        if(v instanceof String s) return "\"" + s + "\"";
        if(v instanceof arc.func.Prov || v instanceof arc.func.Func || v.getClass().isSynthetic()) return "[gray]function";
        String n = className(v);
        if(v.getClass().getName().startsWith("mindustry.")){
            try{
                Object nm = v.getClass().getField("name").get(v);
                if(nm instanceof String str && !str.isEmpty()) return n + " [gray](" + str + ")";
            }catch(Throwable ignored){}
            return n;
        }
        String s = String.valueOf(v);
        return s.length() > 60 ? s.substring(0, 60) + "…" : s;
    }

    void mark(Table f, Object owner, Field field){
        String key = key(owner, field);
        f.label(() -> edits.containsKey(key) ? "[wcwarn]" + WulfsClient.bundle("inspect.changed") : "").padLeft(6f);
    }

    static String key(Object owner, Field field){
        return System.identityHashCode(owner) + ":" + field.getName();
    }

    void set(Object owner, Field field, Object value){
        try{
            remember(owner, field, field.get(owner));
            field.set(owner, value);
            note(owner, field, value);
        }catch(Throwable t){
            WulfsClient.say("[scarlet]" + field.getName() + ": " + t.getMessage());
        }
    }

    void remember(Object owner, Field field, Object old){
        String key = key(owner, field);
        if(!edits.containsKey(key)){
            Edit e = new Edit();
            e.owner = owner; e.field = field; e.original = old; e.content = selected; e.path = path();
            edits.put(key, e);
        }
    }

    void note(Object owner, Field field, Object value){
        Edit e = edits.get(key(owner, field));
        if(e == null) return;
        e.value = value instanceof Color c ? c.cpy() : value;
        //putting the old value back removes the change
        if(Objects.equals(e.original, e.value)) edits.remove(key(owner, field));
    }

    static boolean edited(UnlockableContent c){
        for(Edit e : edits.values()) if(e.content == c) return true;
        return false;
    }

    static void resetAll(){
        for(Edit e : edits.values()){
            try{
                if(e.original instanceof Color c) ((Color)e.field.get(e.owner)).set(c);
                else e.field.set(e.owner, e.original);
            }catch(Throwable ignored){}
        }
        edits.clear();
        WulfsClient.say(WulfsClient.bundle("inspect.reset"));
    }

    /** Where exported override files go. Outside the mods folder, so the game never loads them by itself. */
    public static arc.files.Fi exportFolder(){
        return dataDirectory.child("wulfs-client").child("overrides");
    }

    /**
     * Writes one hjson file per changed block/unit/etc., laid out like a mod's content folder
     * (content/units/dagger.hjson), ready to copy into a mod to make the change permanent.
     */
    void export(){
        if(edits.isEmpty()){
            WulfsClient.say(WulfsClient.bundle("inspect.nochanges"));
            return;
        }
        OrderedMap<UnlockableContent, Seq<Edit>> by = new OrderedMap<>();
        for(Edit e : edits.values()) by.get(e.content, Seq::new).add(e);
        arc.files.Fi root = exportFolder().child("content");
        int files = 0;
        for(var entry : by){
            UnlockableContent c = entry.key;
            //a tree of nested objects: bullet: { damage: 30 }
            OrderedMap<String, Object> tree = new OrderedMap<>();
            Seq<String> skipped = new Seq<>();
            for(Edit e : entry.value){
                String p = e.path.replaceAll("\\.get\\((\\d+)\\)", "[$1]");
                if(p.contains("[")){
                    skipped.add(p + "." + e.field.getName() + ": " + hjsonLiteral(e.value));
                    continue;
                }
                OrderedMap<String, Object> node = tree;
                if(!p.isEmpty()){
                    for(String part : p.split("\\.")){
                        //noinspection unchecked
                        node = (OrderedMap<String, Object>)node.get(part, OrderedMap::new);
                    }
                }
                node.put(e.field.getName(), hjsonLiteral(e.value));
            }
            StringBuilder b = new StringBuilder();
            b.append("# Override for ").append(c.name).append(" (").append(className(c)).append("), exported by Wülfs Client.\n");
            b.append("# Put this file in your mod's content/").append(folder(c)).append("/ folder to keep these changes.\n");
            writeTree(b, tree, 0);
            if(skipped.any()){
                b.append("\n# These changes are inside a list (like weapons). An override can't change one entry of a list\n");
                b.append("# without replacing the whole list, so set them in your mod's code or full definition instead:\n");
                for(String sk : skipped) b.append("# ").append(sk).append("\n");
            }
            root.child(folder(c)).child(c.name + ".hjson").writeString(b.toString());
            files++;
        }
        String path = exportFolder().absolutePath();
        Core.app.setClipboardText(path);
        ui.showInfo(Core.bundle.format("wc.inspect.exported", files, path));
    }

    static String folder(UnlockableContent c){
        return switch(c.getContentType()){
            case block -> "blocks";
            case unit -> "units";
            case item -> "items";
            case liquid -> "liquids";
            case status -> "status";
            case weather -> "weathers";
            case planet -> "planets";
            default -> c.getContentType().name() + "s";
        };
    }

    @SuppressWarnings("unchecked")
    static void writeTree(StringBuilder b, OrderedMap<String, Object> node, int depth){
        StringBuilder padB = new StringBuilder(); for(int pi = 0; pi < depth; pi++) padB.append("  "); String pad = padB.toString();
        for(var e : node){
            if(e.value instanceof OrderedMap<?, ?> m){
                b.append(pad).append(e.key).append(": {\n");
                writeTree(b, (OrderedMap<String, Object>)m, depth + 1);
                b.append(pad).append("}\n");
            }else{
                b.append(pad).append(e.key).append(": ").append(e.value).append("\n");
            }
        }
    }

    void copy(boolean java){
        if(edits.isEmpty()){
            WulfsClient.say(WulfsClient.bundle("inspect.nochanges"));
            return;
        }
        StringBuilder b = new StringBuilder();
        OrderedMap<UnlockableContent, Seq<Edit>> by = new OrderedMap<>();
        for(Edit e : edits.values()) by.get(e.content, Seq::new).add(e);
        for(var entry : by){
            UnlockableContent c = entry.key;
            if(java){
                b.append("// ").append(c.name).append(" (").append(className(c)).append(")\n");
                for(Edit e : entry.value){
                    b.append(e.path.isEmpty() ? "" : e.path + ".").append(e.field.getName()).append(" = ").append(javaLiteral(e.value)).append(";\n");
                }
            }else{
                b.append("# ").append(c.name).append("\n");
                for(Edit e : entry.value){
                    String p = e.path.replaceAll("\\.get\\((\\d+)\\)", "[$1]");
                    if(p.isEmpty()) b.append(e.field.getName()).append(": ").append(hjsonLiteral(e.value)).append("\n");
                    else if(!p.contains("[")){
                        //nested object: bullet: { damage: 30 }
                        String[] parts = p.split("\\.");
                        StringBuilder open = new StringBuilder(), close = new StringBuilder();
                        for(String part : parts){ open.append(part).append(": { "); close.append(" }"); }
                        b.append(open).append(e.field.getName()).append(": ").append(hjsonLiteral(e.value)).append(close).append("\n");
                    }else b.append("# ").append(p).append(".").append(e.field.getName()).append(": ").append(hjsonLiteral(e.value)).append("\n");
                }
            }
            b.append("\n");
        }
        Core.app.setClipboardText(b.toString().trim());
        WulfsClient.say(WulfsClient.bundle("inspect.copied"));
    }

    static String javaLiteral(Object v){
        if(v instanceof Float f) return Strings.autoFixed(f, 5) + "f";
        if(v instanceof Double d) return d.toString();
        if(v instanceof Long l) return l + "L";
        if(v instanceof String s) return "\"" + s.replace("\"", "\\\"") + "\"";
        if(v instanceof Color c) return "Color.valueOf(\"" + c + "\")";
        return String.valueOf(v);
    }

    static String hjsonLiteral(Object v){
        if(v instanceof Float f) return Strings.autoFixed(f, 5);
        if(v instanceof String s) return "\"" + s.replace("\"", "\\\"") + "\"";
        if(v instanceof Color c) return c.toString();
        return String.valueOf(v);
    }

    static class Edit{
        Object owner, original, value;
        Field field;
        UnlockableContent content;
        String path;
    }
}
