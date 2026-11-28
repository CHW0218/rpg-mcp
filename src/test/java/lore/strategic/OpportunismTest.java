package lore.strategic;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import lore.strategic.model.Cause;
import lore.strategic.model.Realm;
import lore.strategic.war.WarDeclaration;
import lore.strategic.war.WarTarget;
import org.junit.jupiter.api.Test;

/** Stage 1 spec b.6, opportunism: a realm with a new ruler draws war for 12 months. */
class OpportunismTest {

	@Test
	void theWeightIsMultipliedForTwelveMonthsAndNoLonger() {
		Fixture f = new Fixture();
		Realm target = f.kingdom(0, 10);
		WarTarget claim = new WarTarget(target.id, Cause.CLAIM, List.of(10), 1.0);
		assertEquals(2.0, WarDeclaration.weight(f.w, claim), "CLAIM weighs 2 at a strength ratio of 1");

		target.lastSuccession = 0;
		f.w.month = 11;
		assertEquals(3.4, WarDeclaration.weight(f.w, claim), 1e-9);
		f.w.month = 12;
		assertEquals(2.0, WarDeclaration.weight(f.w, claim));
	}
}
