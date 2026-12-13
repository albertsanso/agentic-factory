# Dependencies and wiring

## Maven

Manage the versions in the root POM; declare each artifact only where it is used.

| Artifact (`org.albertsanso`, `0.0.1-SNAPSHOT`) | Declare in |
| --- | --- |
| `commons-core` | the domain module, and every inbound adapter module, for the bus interfaces; not a published `-api` module |
| `commandbus-synchronous-inmemory` | the runtime |
| `querybus-synchronous-inmemory` | the runtime |
| `eventbus-synchronous-inmemory` | the runtime; test scope in modules whose tests boot handlers that publish |

```xml
<dependency>
    <groupId>org.albertsanso</groupId>
    <artifactId>commons-core</artifactId>
    <version>0.0.1-SNAPSHOT</version>
</dependency>
```

`commons-core` brings `javax.inject` and `javax.validation`. The snapshots are built locally, so a CI machine or container build has to build the libraries first.

## Which wiring applies

Spring 7 (Boot 4) ignores `javax.inject`; Spring 6 (Boot 3) honours both `javax.inject` and `jakarta.inject`.

The library's bus classes are annotated with `jakarta.inject`. Builds from before commit `ce77812` of `commons` use `javax.inject`; the dependency check says when the installed build matters.

| Spring | Bus beans | Annotate handlers, subscribers and services with |
| --- | --- | --- |
| 6.x (Boot 3) | scan `org.albertsanso.commons`, or `@Bean` methods | `javax.inject` or `jakarta.inject` |
| 7.x (Boot 4) | the same; `@Bean` methods only with an older build | `jakarta.inject` |

Tested with Spring 6.2.14 and 7.1.0. In an existing project, keep what it already does if it works.

## Buses by scanning

```java
@SpringBootApplication(scanBasePackages = {"<base>", "org.albertsanso.commons"})
```

Do not add `@Bean` buses as well: that creates a second bus of each type.

## Explicit buses (work with every build and Spring version)

```java
package com.example.runtime;

import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommand;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.SynchronousCommandBus;
import org.albertsanso.commons.event.DomainEvent;
import org.albertsanso.commons.event.DomainEventSubscriber;
import org.albertsanso.commons.event.EventBus;
import org.albertsanso.commons.event.SynchronousEventBus;
import org.albertsanso.commons.query.DomainQuery;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.QueryBus;
import org.albertsanso.commons.query.SynchronousQueryBus;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration(proxyBeanMethods = false)
public class BusConfiguration {

    @Bean
    CommandBus commandBus(List<DomainCommandHandler<? extends DomainCommand>> handlers) {
        return new SynchronousCommandBus(handlers);
    }

    @Bean
    QueryBus queryBus(List<DomainQueryHandler<? extends DomainQuery, ?>> handlers) {
        return new SynchronousQueryBus(handlers);
    }

    @Bean
    EventBus eventBus(List<DomainEventSubscriber<? extends DomainEvent>> subscribers) {
        return new SynchronousEventBus(subscribers);
    }
}
```

An empty list is accepted, so a bus with no handlers yet is fine.

The handlers still have to be beans. With `jakarta.inject.Named` on them (add `jakarta.inject:jakarta.inject-api` to the domain module), ordinary component scanning of `<base>` finds them.

A handler that needs a value only one runtime has (a clock, a setting) can be declared as a `@Bean` in that runtime instead of being annotated, so other runtimes that scan the same packages do not need the value.

## When a push fails

1. `NullPointerException` from `push`: no handler is registered for that exact class. Is the handler annotated for this Spring version, and inside a scanned package?
2. `ClassCastException` at startup: a subclass of a concrete handler was registered.
3. `ClassCastException` where the result is used: the caller's `DomainQueryResponse<X>` differs from the handler's.
4. A subscriber never runs: the handler does not publish, or publishes before the aggregate recorded the event, or the subscriber is not a bean.
