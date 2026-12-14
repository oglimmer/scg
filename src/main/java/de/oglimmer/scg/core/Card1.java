package de.oglimmer.scg.core;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.extern.slf4j.Slf4j;

@Data
@EqualsAndHashCode(callSuper = true)
@Slf4j
public class Card1 extends TargetableCard {

	private static final long serialVersionUID = 1L;

	public Card1() {
		super(1);
	}

	@Override
	public ResultPattern getPattern() {
		return ResultPattern.PLAYER_TARGETCARD;
	}

	@Override
	public void playOnTarget(Player targetPlayer, Integer targetCardNo) {
		Guess guess = new Guess(targetCardNo, targetPlayer);
		guess.processOutcome();
	}

	class Guess {

		private final int targetCardNo;
		private final Card targetPlayersHandCard;
		private final Card guessedCard;
		private final Player targetPlayer;
		private final Message message;

		public Guess(int targetCardNo, Player targetPlayer) {
			this.targetCardNo = targetCardNo;
			this.targetPlayer = targetPlayer;
			this.targetPlayersHandCard = getTargetPlayersHandCard();
			this.guessedCard = Card.get(targetCardNo);
			this.message = new Message(getOwner(), targetPlayer, guessedCard);
		}

		void processOutcome() {
			log.debug("Card1 played on {} who has {} you guessed {}", targetPlayer, targetPlayersHandCard, targetCardNo);
			if (targetCardNo == 1) {
				handleInvalidGuess();
			} else if (guessedCard.getNo() == targetPlayersHandCard.getNo()) {
				handleHitGuess();
			} else {
				handleMissGuess();
			}
		}

		private void handleMissGuess() {
			message.addMsgMiss();
		}

		private void handleHitGuess() {
			message.addMsgTargetDead();
			targetPlayer.killPlayer();
		}

		private void handleInvalidGuess() {
			message.addMsgError();
		}

		private Card getTargetPlayersHandCard() {
			return targetPlayer.getCardHand().getCard(Type.HAND);
		}
	}

	@AllArgsConstructor
	class Message {

		private Player player;
		private Player targetPlayer;
		private Card guessedCard;

		private void addMessages(String msgPlayer, String msgTargetPlayer, String msgOthers) {
			Messages.addTo(msgPlayer, player);
			Messages.addTo(msgTargetPlayer, targetPlayer);
			Messages.addNotTo(msgOthers, player, targetPlayer);
		}

		void addMsgMiss() {
			String msgPlayer = String.format("You played %s on %s and guessed %s. Wrong guess.", getName(),
					targetPlayer.getDisplayName(), guessedCard.getName());
			String msgTargetPlayer = String.format("%s played %s on you and guessed %s. Wrong guess, you are safe.",
					player.getDisplayName(), getName(), guessedCard.getName());
			String msgOthers = String.format("%s played %s on %s and guessed %s. Wrong guess.",
					player.getDisplayName(), getName(), targetPlayer.getDisplayName(), guessedCard.getName());
			addMessages(msgPlayer, msgTargetPlayer, msgOthers);
		}

		void addMsgTargetDead() {
			String msgPlayer = String.format("You played %s on %s and guessed %s. Correct! %s is out.", getName(),
					targetPlayer.getDisplayName(), guessedCard.getName(), targetPlayer.getDisplayName());
			String msgTargetPlayer = String.format("%s played %s on you and guessed your %s. You are out.",
					player.getDisplayName(), getName(), guessedCard.getName());
			String msgOthers = String.format("%s played %s on %s and guessed %s. Correct! %s is out.",
					player.getDisplayName(), getName(), targetPlayer.getDisplayName(), guessedCard.getName(),
					targetPlayer.getDisplayName());
			addMessages(msgPlayer, msgTargetPlayer, msgOthers);
		}

		void addMsgError() {
			String msgPlayer = String.format("You cannot guess %s. Nothing happened.", getName());
			String msgTargetPlayer = String.format("%s played %s on you, but guessed %s. Nothing happened.",
					player.getDisplayName(), getName(), getName());
			String msgOthers = String.format("%s played %s on %s, but guessed %s. Nothing happened.",
					player.getDisplayName(), getName(), targetPlayer.getDisplayName(), getName());
			addMessages(msgPlayer, msgTargetPlayer, msgOthers);
		}
	}
}
