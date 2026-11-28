package lore.strategic.report;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;
import lore.strategic.kernel.Armies;
import lore.strategic.kernel.Economy;
import lore.strategic.kernel.Names;
import lore.strategic.kernel.Realms;
import lore.strategic.kernel.WorldTuning;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.Site;
import lore.strategic.model.World;

/** The final table of realms and provinces as plain text (spec 14). */
public final class WorldReport {
	private WorldReport() {
	}

	public static List<String> lines(World w) {
		List<String> out = new ArrayList<>();
		out.add("World of seed " + w.seed + " at Y" + w.year() + " M" + w.monthOfYear());
		out.add("");
		out.add("REALMS");
		out.add(String.format(Locale.ROOT, "%-3s %-30s %-8s %-10s %5s %8s %6s %6s %4s %5s  %s", "id", "name", "kind",
				"people", "prov", "treasury", "net", "army", "stab", "exh", "ruler"));
		for (Realm r : w.living()) {
			out.add(realm(w, r));
		}
		out.add("");
		out.add("PROVINCES");
		out.add(String.format(Locale.ROOT, "%-3s %-14s %-9s %-9s %-30s %4s %4s %6s %4s  %-22s %s", "id", "name",
				"terrain", "good", "owner", "pros", "dev", "unrest", "fort", "peoples", "sites"));
		for (Province p : w.provinces) {
			out.add(province(w, p));
		}
		return out;
	}

	private static String realm(World w, Realm r) {
		Person ruler = w.person(r.ruler);
		String rulerText = ruler == null ? "-" : ruler.name + " (" + ruler.age(w.month) + ")";
		return String.format(Locale.ROOT, "%-3d %-30s %-8s %-10s %5d %8d %6d %6d %4d %5.1f  %s", r.id, r.name, r.kind,
				Names.people(r.people), Realms.owned(w, r.id).size(), r.treasury, r.income - Economy.upkeep(w, r),
				Armies.total(w, r.id), r.stability, r.exhaustion, rulerText);
	}

	private static String province(World w, Province p) {
		Realm owner = w.realm(p.owner);
		String ownerText = owner == null ? "-" : owner.name;
		if (p.occupied() && w.realm(p.controller) != null) {
			ownerText += " [held by " + p.controller + "]";
		}
		StringJoiner peoples = new StringJoiner(" ");
		for (int people = 0; people < WorldTuning.PEOPLES; people++) {
			if (p.peoples[people] > 0) {
				peoples.add(Names.people(people).substring(0, 2) + p.peoples[people]);
			}
		}
		StringJoiner sites = new StringJoiner(", ");
		for (Site s : p.sites) {
			sites.add(s.kind() + " " + s.tier());
		}
		return String.format(Locale.ROOT, "%-3d %-14s %-9s %-9s %-30s %4d %4.0f %6.0f %4d  %-22s %s", p.id, p.name,
				p.terrain, p.good, ownerText, p.prosperity, p.devastation, p.unrest, p.fort, peoples, sites);
	}
}
