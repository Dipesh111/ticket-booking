package com.ticketbooking.event;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "venues")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class Venue {
    @Id
    private UUID id;
    private String name;
    private String address;
    private String city;
}
