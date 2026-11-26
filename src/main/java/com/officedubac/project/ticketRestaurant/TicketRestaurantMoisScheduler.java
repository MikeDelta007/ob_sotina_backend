package com.officedubac.project.ticketRestaurant;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// Regroupe automatiquement, le 1er de chaque mois, tous les tickets restaurant validés des mois
// déjà terminés en une seule expression de besoin par mois (un seul décaissement, au lieu d'un
// par journée) — cf. TicketRestaurantService.regrouperMoisEcoules().
@Component
@RequiredArgsConstructor
public class TicketRestaurantMoisScheduler {

    private final TicketRestaurantService ticketRestaurantService;

    @Scheduled(cron = "0 0 2 1 * *")
    public void regrouper() {
        ticketRestaurantService.regrouperMoisEcoules();
    }
}
