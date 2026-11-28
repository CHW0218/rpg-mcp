package lore.bridge;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import lore.strategic.model.Good;
import lore.strategic.model.Province;
import lore.strategic.model.World;
import lore.strategic.shared.Relations;
import se.hirt.mcp.rpg.rules.Money;

/** What things cost and what labour is paid in a province (code design stage 6, section 2). */
final class Market {
	static final double SIEGE = 1.5, WAR_ARMS = 1.25, OWN_GOOD = 0.8, POOR_GOODS = 0.2, LOWEST = 0.5, HIGHEST = 3;
	static final int POOR_PROSPERITY = 4, PERCENT = 100;
	/** A third off wages where the province is poor. */
	static final double POOR_WAGES = 2.0 / 3;
	/**
	 * In copper: an untrained hireling's day and a day at the modest lifestyle (the installed
	 * Hirelings and Lifestyle Expenses tables; they have no "common" lifestyle).
	 */
	static final long LABOURER_CP = 20, KEEP_CP = 100;

	/** The engine's equipment by the categories prices are given for, with the goods each holds. */
	enum Category {
		FOOD_AND_LODGING(Good.GRAIN, Good.SALT, Good.WINE),
		ARMS_AND_ARMOUR(Good.IRON),
		MOUNTS(Good.LIVESTOCK),
		TOOLS_AND_GOODS(Good.TIMBER, Good.CLOTH, Good.REAGENTS);

		final Set<Good> goods;

		Category(Good first, Good ... rest) {
			goods = EnumSet.of(first, rest);
		}

		String words() {
			return name().toLowerCase().replace('_', ' ');
		}

		/** The category of an engine item type (items.json {@code type}); food is sold as gear. */
		static Category of(String itemType) {
			return switch (itemType) {
			case "WEAPON", "AMMUNITION", "ARMOR", "SHIELD" -> ARMS_AND_ARMOUR;
			case "MOUNT", "TACK", "VEHICLE" -> MOUNTS;
			default -> TOOLS_AND_GOODS;
			};
		}
	}

	private Market() {
	}

	/** market: each category's multiplier in words and number, the local good, wages and keep. */
	static Map<String, Object> of(World w, int province) {
		Province p = w.provinces[province];
		var prices = new LinkedHashMap<String, Object>();
		for (Category c : Category.values()) {
			double x = multiplier(w, p, c);
			prices.put(c.words(), WorldView.Scale.PRICE.word(x) + " (x" + x + ")");
		}
		double wages = p.prosperity < POOR_PROSPERITY ? POOR_WAGES : 1;
		var paid = new LinkedHashMap<String, Object>();
		paid.put("labourer", Money.format(Math.round(LABOURER_CP * wages)));
		paid.put("guard", Money.format(Math.round(Leads.WATCH_WAGE * Money.GP * wages)));
		paid.put("sellsword", Money.format(Math.round(Leads.ESCORT_WAGE * Money.GP * wages)));
		var m = new LinkedHashMap<String, Object>();
		m.put("place", p.name);
		m.put("prices", prices);
		m.put("local_good", p.good.name().toLowerCase() + ", sold cheap");
		m.put("wages_per_day", paid);
		m.put("keep_per_day", Money.format(Math.round(KEEP_CP * multiplier(w, p, Category.FOOD_AND_LODGING))));
		return m;
	}

	/**
	 * From 1: devastation on food, a siege on all, war on arms, the local good cheaper, a poor
	 * province dearer; to two places, within 0.5 to 3.
	 */
	static double multiplier(World w, Province p, Category c) {
		double x = 1 + (c == Category.FOOD_AND_LODGING ? p.devastation / PERCENT : 0);
		x *= p.siege != null ? SIEGE : 1;
		x *= c == Category.ARMS_AND_ARMOUR && p.owner != World.NONE && Relations.inWar(w, p.owner) ? WAR_ARMS : 1;
		x *= c.goods.contains(p.good) ? OWN_GOOD : 1;
		x += p.prosperity < POOR_PROSPERITY ? POOR_GOODS : 0;
		return Math.clamp(Math.round(x * PERCENT) / (double) PERCENT, LOWEST, HIGHEST);
	}
}
