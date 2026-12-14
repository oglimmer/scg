package de.oglimmer.scg.discord;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import de.oglimmer.scg.core.Card;
import de.oglimmer.scg.core.Game;
import de.oglimmer.scg.core.Player;
import de.oglimmer.scg.core.Type;
import de.oglimmer.scg.web.GameManager;
import de.oglimmer.scg.web.GameTurn;
import de.oglimmer.scg.web.ScgProperties;
import lombok.extern.slf4j.Slf4j;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.GenericComponentInteractionCreateEvent;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.InteractionContextType;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.requests.GatewayIntent;

/**
 * Discord play: "/scg" starts a game in a channel. Each turn the current player gets a DM with one button per card.
 * Cards that need a target ask for it with dropdowns. Component ids carry all state:
 * scg:gameId:playerId:turnNo:cardSlot[:targetPlayerNo]
 */
@Slf4j
public class DiscordListener extends ListenerAdapter {

	private static final String COMMAND = "scg";
	private static final String HELP_COMMAND = "scg-help";
	private static final int MAX_OPTION_LENGTH = 100;
	private static final String[] PLAYER_OPTIONS = { "player2", "player3", "player4" };

	public static JDA connect(String token) throws InterruptedException {
		JDA jda = JDABuilder.createLight(token, List.<GatewayIntent>of()) /* guild + channel cache is always on */.addEventListeners(new DiscordListener()).build();
		jda.awaitReady();
		jda.updateCommands()
				.addCommands(Commands.slash(COMMAND, "Start a new Simple Card Game. You play too.")
						.addOption(OptionType.USER, PLAYER_OPTIONS[0], "Second player", true)
						.addOption(OptionType.USER, PLAYER_OPTIONS[1], "Third player", false)
						.addOption(OptionType.USER, PLAYER_OPTIONS[2], "Fourth player", false)
						.setContexts(InteractionContextType.GUILD),
						Commands.slash(HELP_COMMAND, "Show the rules of the Simple Card Game."))
				.queue();
		return jda;
	}

	@Override
	public synchronized void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
		if (HELP_COMMAND.equals(event.getName())) {
			sendHelp(event);
			return;
		}
		if (!COMMAND.equals(event.getName())) {
			return;
		}
		Map<String, String> players = new LinkedHashMap<>(); // discord id -> name
		players.put(event.getUser().getId(), name(event.getMember(), event.getUser().getEffectiveName()));
		for (String option : PLAYER_OPTIONS) {
			OptionMapping om = event.getOption(option);
			if (om == null) {
				continue;
			}
			if (om.getAsUser().isBot() || players.containsKey(om.getAsUser().getId())) {
				event.reply("Please choose other people. You are in the game already, and bots cannot play.")
						.setEphemeral(true).queue();
				return;
			}
			players.put(om.getAsUser().getId(), name(om.getAsMember(), om.getAsUser().getEffectiveName()));
		}

		Game game = GameManager.INSTANCE.addGame();
		game.setAutoSave(true);
		game.setChannelId(event.getChannel().getId());
		players.forEach((id, name) -> game.addPlayer(name).setDiscordId(id));
		game.start();
		game.persist();

		Player first = game.getTurn().getCurrentPlayer();
		String mentions = players.keySet().stream().map(id -> "<@" + id + ">").collect(Collectors.joining(", "));
		event.reply("🃏 New game with " + mentions + "! <@" + first.getDiscordId()
				+ "> starts. At your turn I send you your cards as a direct message.").queue();
		DiscordSender.sendTurn(first, "🃏 **Your turn!**", game);
	}

	@Override
	public void onButtonInteraction(ButtonInteractionEvent event) {
		onMove(event, List.of());
	}

	@Override
	public void onStringSelectInteraction(StringSelectInteractionEvent event) {
		onMove(event, event.getValues());
	}

	private synchronized void onMove(GenericComponentInteractionCreateEvent event, List<String> picked) {
		String[] id = event.getComponentId().split(":");
		if (id.length < 5 || !DiscordSender.ID_PREFIX.equals(id[0])) {
			return;
		}
		try {
			Game game = GameManager.INSTANCE.getGame(id[1]);
			Player player = game == null ? null : game.getPlayer(id[2]);
			if (player == null || !event.getUser().getId().equals(player.getDiscordId())
					|| !player.isCurrentPlayer() || game.getTurn().getTurnNo() != Integer.parseInt(id[3])) {
				event.reply("This button is old or not for you. Use the buttons in your newest message.")
						.setEphemeral(true).queue();
				return;
			}
			// command as the core expects it: cardSlot[-targetPlayerNo[-guessedCardNo]]
			List<String> command = new ArrayList<>(Arrays.asList(id).subList(4, id.length));
			command.addAll(picked);
			Card card = player.getCardHand().getCard(Type.fromOrdinal(Integer.parseInt(command.get(0))));

			if (command.size() == 1 && card.getPattern().isPlayer()) {
				List<Player> targets = validTargets(game, card);
				if (targets.size() == 1) {
					command.add(Integer.toString(targets.get(0).getNo())); // only one choice: no need to ask
				}
			}
			if (command.size() == 1 && card.getPattern().isPlayer()) {
				askTargetPlayer(event, player, card, validTargets(game, card));
			} else if (command.size() == 2 && card.getPattern().isTargetCard()) {
				askGuessedCard(event, command, game.getPlayer(Integer.parseInt(command.get(1))));
			} else {
				List<String> outcome = new GameTurn(game, player, String.join("-", command)).process();
				event.reply(outcome == null ? "That move is not allowed. Please try again."
						: DiscordSender.fit(DiscordSender.bullets(outcome) + "\nNow it is the next player's turn."))
						.queue();
			}
		} catch (RuntimeException e) {
			log.error("Failed to process {}", event.getComponentId(), e);
			event.reply("Sorry, something went wrong. Please try again.").setEphemeral(true).queue();
		}
	}

	private static List<Player> validTargets(Game game, Card card) {
		return game.getPlayersSorted().stream()
				.filter(p -> !p.isDead() && p.isTargetable() && card.isTargetValid(p.getNo())).toList();
	}

	private void askTargetPlayer(GenericComponentInteractionCreateEvent event, Player player, Card card,
			List<Player> targets) {
		StringSelectMenu.Builder menu = StringSelectMenu.create(event.getComponentId())
				.setPlaceholder("Choose a player");
		for (Player p : targets) {
			menu.addOption(shorten(p == player ? "Yourself" : p.getDisplayName()), Integer.toString(p.getNo()));
		}
		event.reply("Who do you want to play " + card.getName() + " on?").addComponents(ActionRow.of(menu.build()))
				.queue();
	}

	private void askGuessedCard(GenericComponentInteractionCreateEvent event, List<String> command, Player target) {
		StringSelectMenu.Builder menu = StringSelectMenu.create(event.getComponentId() + ":" + command.get(1))
				.setPlaceholder("Choose a card");
		for (int no = 2; no <= 8; no++) {
			menu.addOption(shorten(no + " – " + Card.get(no).getName()), Integer.toString(no),
					shorten(Card.get(no).getDescription()));
		}
		String who = target.isCurrentPlayer() ? "you have" : target.getDisplayName() + " has";
		event.reply("Which card do you think " + who + "?").addComponents(ActionRow.of(menu.build())).queue();
	}

	/** Discord allows at most 100 characters for the label and the description of a list choice. */
	static String shorten(String text) {
		return text.length() <= MAX_OPTION_LENGTH ? text : text.substring(0, MAX_OPTION_LENGTH - 1) + "…";
	}

	/** Only the asking user sees the answer. The page is in German if their Discord is. */
	private void sendHelp(SlashCommandInteractionEvent event) {
		boolean german = event.getUserLocale().getLocale().startsWith("de");
		String url = ScgProperties.INSTANCE.getRulesUrl() + (german ? "?lang=de" : "?lang=en");
		event.reply(german ? "Hier findest du die Regeln und alle Karten:" : "Here are the rules and all cards:")
				.addComponents(ActionRow.of(Button.link(url, german ? "Regeln öffnen" : "Open the rules")))
				.setEphemeral(true).queue();
	}

	private static String name(Member member, String fallback) {
		return member != null ? member.getEffectiveName() : fallback;
	}
}
