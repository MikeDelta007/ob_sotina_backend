package com.officedubac.project.ticketCarburant;

import jakarta.validation.constraints.*;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;

@Data
public class TicketCarburantRequest {
    @NotBlank
    private String motifId;
    @NotNull
    private LocalDate date;
    // Départ toujours Dakar, résolu côté serveur (cf. TicketCarburantService.creer).
    @NotEmpty
    private List<String> villeArriveeIds;
    @NotNull @Min(1)
    private Integer nombreTicketsDemande;
}
