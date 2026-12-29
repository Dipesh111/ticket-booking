package com.ticketbooking.event;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/** Groups the three small repositories of this module. */
public final class EventRepositories {
    private EventRepositories() {}

    public interface Venues extends JpaRepository<Venue, UUID> {
        List<Venue> findAllByOrderByCityAscNameAsc();
    }

    public interface Events extends JpaRepository<Event, UUID> {
        @EntityGraph(attributePaths = "venue")
        Optional<Event> findWithVenueById(UUID id);

        @EntityGraph(attributePaths = "venue")
        List<Event> findByOrganiserIdOrderByCreatedAtDesc(UUID organiserId);

        @EntityGraph(attributePaths = "venue")
        List<Event> findByStatusOrderByCreatedAtAsc(Event.Status status);
    }

    public interface Shows extends JpaRepository<Show, UUID> {
        @EntityGraph(attributePaths = {"event", "event.venue"})
        Optional<Show> findWithEventById(UUID id);

        List<Show> findByEventIdOrderByStartsAt(UUID eventId);
    }
}
