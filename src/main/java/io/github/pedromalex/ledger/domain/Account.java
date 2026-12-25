package io.github.pedromalex.ledger.domain;

import java.util.Currency;
import java.util.Objects;
import java.util.Optional;

/**
 * A place where money is recorded (GLOSSARY.md, "Conta"): it has an owner, a currency and a type.
 *
 * <p>A customer account always carries its holder's document and belongs to the client that opened it; an
 * internal account ({@code settlement}, {@code fees}) belongs to the system, uses its name as holder and has
 * neither document nor owning client.
 */
public final class Account {

    /** Matches the {@code holder_name} column of {@code account}. */
    public static final int MAX_HOLDER_NAME_LENGTH = 200;

    private final AccountId id;
    private final AccountType type;
    private final Currency currency;
    private final String holderName;
    private final TaxId taxId;
    private final ClientId owner;

    private Account(AccountId id, AccountType type, Currency currency, String holderName, TaxId taxId,
                    ClientId owner) {
        this.id = Objects.requireNonNull(id, "id");
        this.type = Objects.requireNonNull(type, "type");
        this.currency = Objects.requireNonNull(currency, "currency");
        this.holderName = requireValidHolderName(holderName);
        if ((type == AccountType.CUSTOMER) != (taxId != null)) {
            throw new IllegalArgumentException("A customer account has a document and an internal account has none");
        }
        this.taxId = taxId;
        if ((type == AccountType.CUSTOMER) != (owner != null)) {
            throw new IllegalArgumentException("A customer account has an owning client and an internal account has none");
        }
        this.owner = owner;
    }

    /** Opens a customer account that belongs to {@code owner}. The holder name is trimmed. */
    public static Account openCustomer(AccountId id, ClientId owner, String holderName, TaxId taxId,
                                       Currency currency) {
        Objects.requireNonNull(taxId, "taxId");
        Objects.requireNonNull(owner, "owner");
        return new Account(id, AccountType.CUSTOMER, currency, holderName == null ? null : holderName.strip(), taxId,
                owner);
    }

    public static Account restoreCustomer(AccountId id, ClientId owner, Currency currency, String holderName,
                                          TaxId taxId) {
        Objects.requireNonNull(taxId, "taxId");
        Objects.requireNonNull(owner, "owner");
        return new Account(id, AccountType.CUSTOMER, currency, holderName, taxId, owner);
    }

    /** Internal accounts are created by migration, never by the application. */
    public static Account restoreInternal(AccountId id, Currency currency, String name) {
        return new Account(id, AccountType.INTERNAL, currency, name, null, null);
    }

    public AccountId id() {
        return id;
    }

    public AccountType type() {
        return type;
    }

    public Currency currency() {
        return currency;
    }

    public String holderName() {
        return holderName;
    }

    /** Empty for internal accounts. */
    public Optional<TaxId> taxId() {
        return Optional.ofNullable(taxId);
    }

    /** Empty for internal accounts, which belong to the system. */
    public Optional<ClientId> owner() {
        return Optional.ofNullable(owner);
    }

    /** Internal accounts belong to no client, so this is false for every client. */
    public boolean isOwnedBy(ClientId client) {
        return owner != null && owner.equals(client);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Account that
                && id.equals(that.id)
                && type == that.type
                && currency.equals(that.currency)
                && holderName.equals(that.holderName)
                && Objects.equals(taxId, that.taxId)
                && Objects.equals(owner, that.owner);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    // The document's own toString is masked, so this is safe to log (threat T9).
    @Override
    public String toString() {
        return "Account[id=" + id.value() + ", type=" + type + ", currency=" + currency + "]";
    }

    private static String requireValidHolderName(String holderName) {
        if (holderName == null || holderName.isBlank()) {
            throw new InvalidHolderNameException("must not be blank");
        }
        if (holderName.length() > MAX_HOLDER_NAME_LENGTH) {
            throw new InvalidHolderNameException("must have at most " + MAX_HOLDER_NAME_LENGTH + " characters");
        }
        if (holderName.chars().anyMatch(Character::isISOControl)) {
            throw new InvalidHolderNameException("must not contain control characters");
        }
        return holderName;
    }
}
