package dev.asf.channels.core.domain.port;

import dev.asf.channels.core.domain.model.NoticeKind;

/** Counts messages. */
public interface ChatMeter {

    void sent(NoticeKind kind);

    /** Refused for good, or given up. */
    void failed(NoticeKind kind);
}
