package dev.asf.controlplane;

import dev.asf.channels.core.domain.model.Contact;
import dev.asf.channels.core.domain.port.Contacts;
import java.util.List;
import java.util.Optional;

/** Who has a chat account follows from the users file. */
final class ChannelContacts implements Contacts {

    private final List<Contact> contacts;

    ChannelContacts(ApiUsers users) {
        this.contacts = users.withSlack().stream()
                .map(user -> new Contact(user.name(), user.slack(), user.operator(), users.loginOf(user.name())))
                .toList();
    }

    @Override
    public List<Contact> all() {
        return contacts;
    }

    @Override
    public Optional<Contact> ofAccount(String account) {
        return contacts.stream().filter(contact -> contact.account().equals(account)).findFirst();
    }
}
