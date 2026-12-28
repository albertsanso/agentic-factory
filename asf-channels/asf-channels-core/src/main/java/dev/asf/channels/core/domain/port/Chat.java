package dev.asf.channels.core.domain.port;

import dev.asf.channels.core.ChatFailure;
import dev.asf.channels.core.domain.model.ChatRef;
import dev.asf.channels.core.domain.model.MessageContent;

/** A chat system. Both calls fail with a {@link ChatFailure}. */
public interface Chat {

    /** A direct message to the account. */
    ChatRef post(String account, MessageContent content);

    void update(ChatRef message, MessageContent content);
}
