package io.github.pedromalex.ledger.adapters.out.rail;

/** Thrown when the simulator is told about a second, different transfer with an endToEndId already booked. */
class EndToEndIdAlreadyUsedException extends RuntimeException {

    EndToEndIdAlreadyUsedException() {
        super("This endToEndId already names another transfer");
    }
}
