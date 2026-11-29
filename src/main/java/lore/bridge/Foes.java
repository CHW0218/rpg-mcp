package lore.bridge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lore.strategic.model.Province;
import lore.strategic.model.World;
import lore.strategic.troubles.Trouble;
import lore.strategic.troubles.Troubles;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Ref;

/**
 * A den's foes as engine characters (code design kernel, A3: work is resolved by doing it): met at
 * the den, each bound to it; when the last falls by the band's hand, the death hook carries out the
 * harm, and its trouble ends with no further call.
 */
final class Foes {
	private Foes() {
	}

	/** meet a den: its foes, made once, with their leader. */
	static Map<String, Object> meet(Kernel.Call c, Noun.Den d) {
		World w = c.w();
		Province p = w.provinces[d.province()];
		Trouble t = d.trouble() == null ? null
				: Troubles.of(p).stream().filter(x -> x.kind() == d.trouble()).findFirst().orElse(null);
		String away = Kernel.away(c, d);
		if (t == null || t.kind() == lore.strategic.model.TroubleKind.FEUD || away != null) {
			return Kernel
					.nothing(away != null ? away : d.name(w) + " has no foes the world counts: fight them as told");
		}
		Dens.Den den = Dens.of(w, p, t);
		List<String> made = new ArrayList<>();
		for (int i = 1; i <= den.count(); i++) {
			boolean leads = i == 1 && den.leader() != null;
			made.add(People.character(c.tx(), c.cid(), c.rules(), Binds.Kind.FOE, d.key() + "#" + i,
					leads ? Dens.BANDIT_CAPTAIN : den.block(), leads ? den.leader() : den.what() + " " + i, den.what(),
					0, d.province()));
		}
		var m = new LinkedHashMap<String, Object>();
		m.put("did", "met: " + den.foes() + ", at " + den.where(w, WorldSync.bound(c.tx(), c.cid())));
		m.put("foes", made);
		return m;
	}

	/** A foe fell: when none of the den stands and the band fought them, the den is harmed. */
	static void onDeath(Tx tx, long cid, World w, Binds.Bind b, boolean party) {
		String den = b.worldRef().substring(0, b.worldRef().indexOf('#'));
		boolean standing = Binds.all(tx, cid, Binds.Kind.FOE).stream()
				.filter(f -> f.worldRef().startsWith(den + "#") && f.id() != b.id()).anyMatch(f -> !"DEAD"
						.equals(tx.get("character", Ref.id(f.engineRef(), Ref.CHARACTER)).str("life_state")));
		String[] k = den.split(":");
		Noun.Den d = new Noun.Den(Integer.parseInt(k[1]), lore.strategic.model.TroubleKind.valueOf(k[2].toUpperCase()));
		if (!standing && party) {
			Work.harm(new Kernel.Call(tx, cid, w, null, null, Bridge.Act.of("harm", den, "fought")), d);
		}
	}
}
