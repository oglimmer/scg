package de.oglimmer.scg.discord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import de.oglimmer.scg.core.Card;
import de.oglimmer.scg.core.Game;
import de.oglimmer.scg.core.Messages;
import de.oglimmer.scg.core.Player;
import de.oglimmer.scg.core.Type;
import de.oglimmer.scg.web.GameManager;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.interactions.DiscordLocale;

class DiscordListenerTest {

	private static final String NOT_VALID = "This button is old or not for you. Use the buttons in your newest message.";

	private final Game game = GameManager.INSTANCE.addGame();
	private final Player current;

	DiscordListenerTest() {
		game.addPlayer("a").setDiscordId("1");
		game.addPlayer("b").setDiscordId("2");
		game.start();
		current = game.getTurn().getCurrentPlayer();
	}

	private String click(String userId, int turnNo) {
		ButtonInteractionEvent event = mock(ButtonInteractionEvent.class, RETURNS_DEEP_STUBS);
		when(event.getComponentId()).thenReturn(String.join(":", "scg", game.getId(), current.getId(),
				Integer.toString(turnNo), "1"));
		when(event.getUser().getId()).thenReturn(userId);
		new DiscordListener().onButtonInteraction(event);
		ArgumentCaptor<String> reply = ArgumentCaptor.forClass(String.class);
		verify(event).reply(reply.capture());
		return reply.getValue();
	}

	@Test
	void otherUserCannotPlay() {
		String other = current.getDiscordId().equals("1") ? "2" : "1";
		assertEquals(NOT_VALID, click(other, game.getTurn().getTurnNo()));
	}

	@Test
	void oldButtonCannotPlay() {
		assertEquals(NOT_VALID, click(current.getDiscordId(), game.getTurn().getTurnNo() - 1));
	}

	@Test
	void currentPlayerCanPlay() {
		String reply = click(current.getDiscordId(), game.getTurn().getTurnNo());
		assertNotEquals(NOT_VALID, reply);
		assertNotEquals("Sorry, something went wrong. Please try again.", reply);
	}

	@Test
	void onlyOneTargetIsPickedWithoutAsking() {
		// 2 players: Spy can only target the other one
		current.getCardHand().getCards().clear();
		current.getCardHand().addCard(Card.get(2), Type.HAND);
		current.getCardHand().addCard(Card.get(4), Type.DRAWN);
		String reply = click(current.getDiscordId(), game.getTurn().getTurnNo());
		assertTrue(reply.startsWith("• You played Spy on "), reply);
	}

	@Test
	void guessListWorksWithLongRuleTexts() {
		// 2 players: Target goes straight to the guess list, which shows every card's rule text
		current.getCardHand().getCards().clear();
		current.getCardHand().addCard(Card.get(1), Type.HAND);
		current.getCardHand().addCard(Card.get(4), Type.DRAWN);
		String reply = click(current.getDiscordId(), game.getTurn().getTurnNo());
		assertTrue(reply.startsWith("Which card do you think "), reply);
	}

	@Test
	void helpLinksToTheRulesInTheUsersLanguage() {
		SlashCommandInteractionEvent event = mock(SlashCommandInteractionEvent.class, RETURNS_DEEP_STUBS);
		when(event.getName()).thenReturn("scg-help");
		when(event.getUserLocale()).thenReturn(DiscordLocale.GERMAN);
		new DiscordListener().onSlashCommandInteraction(event);
		ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
		verify(event).reply(text.capture());
		assertEquals("Hier findest du die Regeln und alle Karten:", text.getValue());
		ArgumentCaptor<ActionRow> row = ArgumentCaptor.forClass(ActionRow.class);
		verify(event.reply(text.getValue())).addComponents(row.capture());
		assertEquals("https://scg.oglimmer.com/?lang=de", row.getValue().getButtons().get(0).getUrl());
	}

	@Test
	void turnTextIsPlainAndShowsNewMessagesOnce() {
		Player other = game.getPlayers().get(0) == current ? game.getPlayers().get(1) : game.getPlayers().get(0);
		Messages.addTo("Anna played Spy.", current);
		String text = DiscordSender.turnText(current, "Your turn!", game, List.of());
		assertTrue(text.contains("• Anna played Spy."), text);
		assertTrue(text.contains("• You — in the game"), text);
		assertTrue(text.contains("• " + other.getDisplayName() + " — in the game"), text);
		assertTrue(text.contains("Played so far: nothing yet"), text);
		assertTrue(current.getMessages().getUnseen().isEmpty());
	}

	@Test
	void joinsBothCardsIntoOnePicture() throws Exception {
		byte[] png = DiscordSender.joinCardImages(List.of(Card.get(1), Card.get(8)));
		java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
		assertEquals(2 * 600 + 16, image.getWidth());
		assertEquals(900, image.getHeight());
	}

	@Test
	void fitCutsEnd() {
		String fitted = DiscordSender.fit("x".repeat(2500));
		assertEquals(2000, fitted.length());
		assertTrue(fitted.endsWith("…"));
	}
}
