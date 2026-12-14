package de.oglimmer.scg.web;

import java.util.List;

import de.oglimmer.scg.core.Game;
import de.oglimmer.scg.core.GameEndException;
import de.oglimmer.scg.core.Messages;
import de.oglimmer.scg.core.Play;
import de.oglimmer.scg.core.Player;
import de.oglimmer.scg.discord.DiscordSender;

public class GameTurn {

	private Game game;
	private String[] firstRow;
	protected Player currentPlayer;
	protected List<String> outcome;

	public GameTurn(Game game, Player player, String firstRow) {
		this.firstRow = firstRow.split("-");
		this.game = game;
		this.currentPlayer = player;
		if (!currentPlayer.isCurrentPlayer()) {
			throw new IllegalStateException("It is not your turn.");
		}
	}

	/**
	 * @return the new messages for the player, or null if the play was invalid
	 */
	public List<String> process() {
		outcome = null;
		processValidPlayer();
		return outcome;
	}

	private void processValidPlayer() {
		try {
			processPlay();
		} catch (GameEndException e) {
			processGameEnd(e);
		}
	}

	private void processPlay() throws GameEndException {
		Play play = game.getTurn().getPlay(firstRow);
		if (play.play()) {
			processValidOutcome();
		} else {
			processInvalidOutcome();
		}
	}

	private void processInvalidOutcome() {
		DiscordSender.sendTurn(game.getTurn().getCurrentPlayer(), "That move did not work. Please try again.", game);
	}

	protected void processValidOutcome() {
		getLastTurnsMessages();
		sendNextPlayer();
	}

	private void sendNextPlayer() {
		DiscordSender.sendTurn(game.getTurn().getCurrentPlayer(), "🃏 **Your turn!**", game);
	}

	private void getLastTurnsMessages() {
		outcome = currentPlayer.getMessages().getUnseen();
	}

	private void processGameEnd(GameEndException e) {
		Messages.addTo(String.format("Game over. Winner: %s", e.getWinner()), game);
		getLastTurnsMessages();
		game.getTurn().setCurrentPlayer(null);
		String text = GameEndTextBuilder.build(game, e.getWinner());
		for (Player p : game.getPlayers()) {
			DiscordSender.sendGameEnd(p, text);
		}
		DiscordSender.announce(game, text);
	}

}
