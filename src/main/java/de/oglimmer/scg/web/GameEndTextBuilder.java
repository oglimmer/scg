package de.oglimmer.scg.web;

import de.oglimmer.scg.core.Game;
import de.oglimmer.scg.core.Player;
import de.oglimmer.scg.core.Type;
import de.oglimmer.scg.printer.PrinterGamePlan;

public class GameEndTextBuilder {

	public static String build(Game game, String winner) {
		StringBuilder buff = new StringBuilder();
		buff.append("🏆 **Game over! Winner: ").append(winner).append("**").append(PrinterGamePlan.CR);
		buff.append(PrinterGamePlan.CR).append("Cards at the end:").append(PrinterGamePlan.CR);
		for (Player p : game.getPlayersSorted()) {
			buff.append("• ").append(p.getDisplayName()).append(": ");
			buff.append(p.isDead() ? "out" : p.getCardHand().getCard(Type.HAND).getName());
			buff.append(PrinterGamePlan.CR);
		}
		return buff.toString();
	}
}
