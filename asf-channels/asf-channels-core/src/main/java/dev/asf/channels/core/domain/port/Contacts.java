package dev.asf.channels.core.domain.port;

import dev.asf.channels.core.domain.model.Contact;
import java.util.List;
import java.util.Optional;

/** Who of the users of the factory has a chat account. */
public interface Contacts {

    List<Contact> all();

    Optional<Contact> ofAccount(String account);
}
