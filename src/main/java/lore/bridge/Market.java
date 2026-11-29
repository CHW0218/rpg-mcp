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
	static final int POOR_PROSPERITY = 4, PERCENT = 100, GUARD_GP = 1;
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
		var paid = new LinkedHashMap<String, Object>();
		paid.put("labourer", Money.format(wageCp(p, LABOURER_CP)));
		paid.put("guard", wage(p, GUARD_GP));
		paid.put("sellsword", wage(p, Wants.SWORD_GP));
		var m = new LinkedHashMap<String, Object>();
		m.put("place", p.name);
		m.put("prices", prices);
		m.put("local_good", p.good.name().toLowerCase() + ", sold cheap");
		m.put("wages_per_day", paid);
		m.put("keep_per_day", Money.format(Math.round(KEEP_CP * multiplier(w, p, Category.FOOD_AND_LODGING))));
		return m;
	}

	/** A day's wage of {@code gp} here, a third less where the province is poor. */
	static String wage(Province p, int gp) {
		return Money.format(wageCp(p, gp * Money.GP));
	}

	static long wageCp(Province p, long cp) {
		return Math.round(cp * (p.prosperity < POOR_PROSPERITY ? POOR_WAGES : 1));
	}

	/**
	 * From 1: devastation and the season on food, a siege on all, war on arms, the local good
	 * cheaper, a poor province dearer; to two places, within 0.5 to 3.
	 */
	static double multiplier(World w, Province p, Category c) {
		double x = c == Category.FOOD_AND_LODGING ? (1 + p.devastation / PERCENT) * Seasons.FOOD[w.season().ordinal()]
				: 1;
		x *= p.siege != null ? SIEGE : 1;
		x *= c == Category.ARMS_AND_ARMOUR && p.owner != World.NONE && Relations.inWar(w, p.owner) ? WAR_ARMS : 1;
		x *= c.goods.contains(p.good) ? OWN_GOOD : 1;
		x += p.prosperity < POOR_PROSPERITY ? POOR_GOODS : 0;
		return Math.clamp(Math.round(x * PERCENT) / (double) PERCENT, LOWEST, HIGHEST);
	}
}
