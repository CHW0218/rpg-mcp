package lore.bridge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import lore.strategic.model.Province;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import lore.strategic.troubles.Trouble;
import lore.strategic.troubles.Troubles;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Ref;

/**
 * A den's foes as engine characters (code design kernel, A3: work is resolved by doing it): met at
 * the den, each bound to it as long as the den is the one they were made for; when a fight with
 * them ends wherever it was fought and none stands, dead or fled, the den is harmed and its trouble
 * or lair ends with no further call.
 */
final class Foes {
	private Foes() {
	}

	/** meet a den: its foes, made once, with their leader. */
	static Map<String, Object> meet(Kernel.Call c, Noun.Den d) {
		World w = c.w();
		Dens.Den den = den(w, d);
		String away = Kernel.away(c, d);
		if (den == null || away != null) {
			return Kernel.nothing(away != null ? away : d.trouble() == TroubleKind.FEUD
					? "a feud is two houses, not foes: their heads make peace"
					: d.name(w) + " has no foes the world counts: fight them as told (for you, not the player)");
		}
		List<String> made = new ArrayList<>();
		long at = c.tx().get("campaign", c.cid()).lng("current_location_id");
		for (int i = 1; i <= den.count(); i++) {
			boolean leads = i == 1 && den.leader() != null;
			String foe = People.character(c.tx(), c.cid(), c.rules(), Binds.Kind.FOE, group(w, d) + i,
					leads ? Dens.BANDIT_CAPTAIN : den.block(), leads ? den.leader() : den.what() + " " + i, den.what(),
					0, d.province());
			// They are met where the band meets them.
			c.tx().update("character", Ref.id(foe, Ref.CHARACTER), Map.of("location_id", at));
			made.add(foe);
		}
		var m = new LinkedHashMap<String, Object>();
		m.put("did", "met: " + den.foes() + ", at " + den.where(w, WorldSync.bound(c.tx(), c.cid())));
		m.put("foes", made);
		return m;
	}

	/** The den as it stands now, or null: a feud has no foes, an ended one none. */
	private static Dens.Den den(World w, Noun.Den d) {
		Province p = w.provinces[d.province()];
		if (d.trouble() == null) {
			return p.lair() == null ? null : Dens.lair(w, p);
		}
		Trouble t = trouble(p, d.trouble());
		return t == null || t.kind() == TroubleKind.FEUD ? null : Dens.of(w, p, t);
	}

	private static Trouble trouble(Province p, TroubleKind kind) {
		return Troubles.of(p).stream().filter(x -> x.kind() == kind).findFirst().orElse(null);
	}

	/**
	 * The key its foes share: the den's, and what made this den (the month its trouble began, or
	 * the lair's making and strength), so that a den that rises again has foes of its own.
	 */
	private static String group(World w, Noun.Den d) {
		Province p = w.provinces[d.province()];
		return d.key() + "#" + (d.trouble() == null ? p.lair().monthCreated() + "t" + p.lair().tier()
				: String.valueOf(trouble(p, d.trouble()).since())) + "-";
	}

	/** A fight ended (point 4): each den whose foes were in it is harmed if none of it stands. */
	static List<String> fought(Tx tx, long cid, long encounter) {
		World w = WorldStore.world(tx, cid);
		List<String> out = new ArrayList<>();
		if (w == null) {
			return out;
		}
		var groups = new TreeSet<String>();
		tx.query("SELECT character_id FROM encounter_participant WHERE encounter_id = ? ORDER BY id", encounter)
				.forEach(r -> {
					Binds.Bind b = Binds.byEngine(tx, cid, Ref.of(Ref.CHARACTER, r.lng("character_id")));
					if (b != null && b.kind() == Binds.Kind.FOE) {
						groups.add(b.worldRef().substring(0, b.worldRef().lastIndexOf('-') + 1));
					}
				});
		groups.forEach(g -> out.addAll(check(tx, cid, w, g)));
		return out;
	}

	/** The den of foes {@code group} ends when it is still that den and none of its foes stands. */
	private static List<String> check(Tx tx, long cid, World w, String group) {
		String key = group.substring(0, group.indexOf('#'));
		String[] k = key.split(":");
		Noun.Den d = new Noun.Den(Integer.parseInt(k[1]),
				k[2].equals(Noun.LAIR) ? null : TroubleKind.valueOf(k[2].toUpperCase()));
		boolean stands = Binds.all(tx, cid, Binds.Kind.FOE).stream().filter(f -> f.worldRef().startsWith(group))
				.anyMatch(f -> {
					long id = Ref.id(f.engineRef(), Ref.CHARACTER);
					return !"DEAD".equals(tx.get("character", id).str("life_state")) && tx.count(
							"SELECT COUNT(*) FROM encounter_participant WHERE character_id = ? AND status = 'FLED'",
							id) == 0;
				});
		return stands || den(w, d) == null || !group.equals(group(w, d)) ? List.of() : Moves
				.lines(Work.end(new Kernel.Call(tx, cid, w, null, null, Bridge.Act.of("harm", key, "fought")), d));
	}
}
