package de.oglimmer.scg.discord;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import javax.imageio.ImageIO;

import de.oglimmer.scg.core.AssociatedCard;
import de.oglimmer.scg.core.Card;
import de.oglimmer.scg.core.CardStack;
import de.oglimmer.scg.core.Game;
import de.oglimmer.scg.core.Player;
import de.oglimmer.scg.core.Type;
import de.oglimmer.scg.web.CardRenderer;
import lombok.extern.slf4j.Slf4j;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.utils.FileUpload;

/**
 * Sends game messages to players (as DMs) and to the game's channel. Does nothing while no bot is connected (tests,
 * command line).
 */
@Slf4j
public class DiscordSender {

	static final String ID_PREFIX = "scg";
	private static final int MAX_MESSAGE_LENGTH = 2000;
	private static final String NL = "\n";
	/** The card a player must play when holding it together with a card that is not playable */
	private static final int MUST_PLAY_CARD = 7;
	private static final int CARD_GAP = 16;

	private static volatile JDA jda;

	public static void start(JDA connectedJda) {
		jda = connectedJda;
	}

	public static void close() {
		if (jda != null) {
			jda.shutdown();
			jda = null;
		}
	}

	/** DM to the current player: what happened, the table, and the two cards as pictures with play buttons. */
	public static void sendTurn(Player player, String title, Game game) {
		if (jda == null) {
			return;
		}
		List<Card> cards = new ArrayList<>();
		for (AssociatedCard ac : player.getCardHand().getAssociatedCards()) {
			if (ac.getType() == Type.HAND || ac.getType() == Type.DRAWN) {
				cards.add(ac.getCard());
			}
		}
		send(player, turnText(player, title, game, cards), cardImages(cards), cardButtons(player, game));
	}

	/** DM to a player who is out. The current player already sees it in the reply to their move. */
	public static void sendOut(Player player) {
		if (jda == null || player.isCurrentPlayer()) {
			return;
		}
		send(player, "☠️ **You are out of this round.**" + NL + bullets(player.getMessages().getUnseen()) + NL
				+ "I send you a message when the game ends.", List.of(), List.of());
	}

	public static void sendGameEnd(Player player, String gameEndText) {
		if (jda == null) {
			return;
		}
		List<String> unseen = player.getMessages().getUnseen();
		String text = unseen.isEmpty() ? gameEndText
				: "**What happened**" + NL + bullets(unseen) + NL + gameEndText;
		send(player, text, List.of(), List.of());
	}

	public static void announce(Game game, String msg) {
		if (jda == null || game.getChannelId() == null) {
			return;
		}
		MessageChannel channel = jda.getChannelById(MessageChannel.class, game.getChannelId());
		if (channel == null) {
			log.warn("Channel {} of game {} not found", game.getChannelId(), game.getId());
			return;
		}
		channel.sendMessage(fit(msg)).queue();
	}

	static String turnText(Player player, String title, Game game, List<Card> cards) {
		StringBuilder text = new StringBuilder(title).append(NL).append(NL);

		List<String> unseen = player.getMessages().getUnseen();
		if (!unseen.isEmpty()) {
			text.append("**What happened**").append(NL).append(bullets(unseen)).append(NL);
		} else if (game.getStackOpen().getCards().isEmpty()) {
			text.append("The game has started.").append(NL).append(NL);
		}

		text.append("**Players**").append(NL);
		for (Player p : game.getPlayersSorted()) {
			text.append("• ").append(p == player ? "You" : p.getDisplayName()).append(" — ");
			text.append(p.isDead() ? "☠️ out" : !p.isTargetable() ? "🛡️ protected" : "in the game").append(NL);
		}

		text.append(NL).append("Cards left in the deck: ").append(game.getStackHidden().getCards().size()).append(NL);
		text.append("Played so far: ").append(playedCards(game)).append(NL).append(NL);

		List<String> blocked = cards.stream().filter(c -> !c.isPlayable()).map(Card::getName).toList();
		if (!blocked.isEmpty()) {
			text.append("⚠️ You must play ").append(Card.get(MUST_PLAY_CARD).getName())
					.append(" this turn, because you also have ").append(String.join(", ", blocked)).append(".")
					.append(NL).append(NL);
		}
		text.append("**Your cards** — press a button to play one:");
		return text.toString();
	}

	/** e.g. "2× Target, 1× Spy", in card order */
	private static String playedCards(Game game) {
		List<String> parts = new ArrayList<>();
		for (int no = 1; no <= CardStack.NUMBER_OF_CARDS.length; no++) {
			final int cardNo = no;
			long count = game.getStackOpen().getCards().stream().filter(c -> c.getNo() == cardNo).count();
			if (count > 0) {
				parts.add(count + "× " + Card.get(no).getName());
			}
		}
		return parts.isEmpty() ? "nothing yet" : String.join(", ", parts);
	}

	static String bullets(List<String> lines) {
		return lines.stream().map(l -> "• " + l + NL).collect(Collectors.joining());
	}

	private static void send(Player player, String text, List<FileUpload> files, List<Button> buttons) {
		jda.retrieveUserById(player.getDiscordId())
				.flatMap(User::openPrivateChannel)
				.flatMap(channel -> buttons.isEmpty()
						? channel.sendMessage(fit(text)).addFiles(files)
						: channel.sendMessage(fit(text)).addFiles(files).addComponents(ActionRow.of(buttons)))
				.queue(null, e -> {
					log.warn("Failed to DM player {} of game {}", player.getDiscordId(), player.getGame().getId(), e);
					announce(player.getGame(), "<@" + player.getDiscordId()
							+ "> I cannot send you a direct message. Please allow DMs from server members.");
				});
	}

	/**
	 * Both cards side by side in one picture. Discord crops several pictures into a grid, but shows one picture whole.
	 */
	private static List<FileUpload> cardImages(List<Card> cards) {
		return List.of(FileUpload.fromData(joinCardImages(cards), "cards.png").setDescription(cards.stream()
				.map(c -> c.getName() + ": " + c.getDescription()).collect(Collectors.joining(" | "))));
	}

	static byte[] joinCardImages(List<Card> cards) {
		try {
			List<BufferedImage> images = cards.stream().map(CardRenderer::render).toList();
			int width = images.stream().mapToInt(BufferedImage::getWidth).sum() + CARD_GAP * (images.size() - 1);
			int height = images.stream().mapToInt(BufferedImage::getHeight).max().orElse(1);
			BufferedImage joined = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = joined.createGraphics();
			int x = 0;
			for (BufferedImage image : images) {
				g.drawImage(image, x, 0, null);
				x += image.getWidth() + CARD_GAP;
			}
			g.dispose();
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(joined, "png", out);
			return out.toByteArray();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** One button per card. The id names game, player, turn and card slot. */
	private static List<Button> cardButtons(Player player, Game game) {
		List<Button> buttons = new ArrayList<>();
		for (AssociatedCard ac : player.getCardHand().getAssociatedCards()) {
			if (ac.getType() == Type.HAND || ac.getType() == Type.DRAWN) {
				Card card = ac.getCard();
				String id = String.join(":", ID_PREFIX, game.getId(), player.getId(),
						Integer.toString(game.getTurn().getTurnNo()), Integer.toString(ac.getType().toOrdinal()));
				buttons.add(Button.primary(id, "Play " + card.getName()).withDisabled(!card.isPlayable()));
			}
		}
		return buttons;
	}

	// shortcut: cuts the end when over Discord's 2000 char limit, split into several messages if that ever hurts
	static String fit(String text) {
		if (text.length() <= MAX_MESSAGE_LENGTH) {
			return text;
		}
		return text.substring(0, MAX_MESSAGE_LENGTH - 1) + "…";
	}
}
