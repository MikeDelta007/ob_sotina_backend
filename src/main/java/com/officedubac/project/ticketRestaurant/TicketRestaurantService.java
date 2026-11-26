package com.officedubac.project.ticketRestaurant;

import com.officedubac.project.expressionBesoin.ExpressionBesoin;
import com.officedubac.project.expressionBesoin.ExpressionBesoinRepository;
import com.officedubac.project.models.User;
import com.officedubac.project.personnel.Personnel;
import com.officedubac.project.personnel.PersonnelRepository;
import com.officedubac.project.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class TicketRestaurantService {

    private static final java.time.format.DateTimeFormatter FORMAT_DATE = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final TicketRestaurantRepository ticketRepo;
    private final UserRepository userRepository;
    private final PersonnelRepository personnelRepository;
    private final ExpressionBesoinRepository expressionBesoinRepo;
    private final com.officedubac.project.caisseAvance.MotifRepository motifRepository;
    private final MotifTicketRestaurantRepository motifTicketRestaurantRepository;

    // ═══════════════════════════════════════════════════════════════
    // CRÉATION (chef de service / Directeur / Admin)
    // ═══════════════════════════════════════════════════════════════
    public TicketRestaurant creer(TicketRestaurantRequest req) {
        // Un ticket restaurant couvre toujours la journée en cours, jamais une autre date.
        LocalDate date = LocalDate.now();
        if (date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY) {
            throw new RuntimeException("Aucune demande de ticket restaurant n'est possible le week-end");
        }

        MotifTicketRestaurant motif = motifTicketRestaurantRepository.findById(req.getMotifId())
                .orElseThrow(() -> new RuntimeException("Motif introuvable"));

        User createur = userRepository.findByLogin(getUsername())
                .orElseThrow(() -> new RuntimeException("Utilisateur introuvable"));

        // Un agent sélectionné peut être un agent avec compte (User) ou sans compte (Personnel),
        // la liste proposée couvrant tout le personnel.
        List<String> agentIds = req.getAgentIds().stream().distinct().collect(java.util.stream.Collectors.toList());
        List<String> agentNoms = new ArrayList<>();
        List<String> agentServices = new ArrayList<>();
        for (String agentId : agentIds) {
            agentNoms.add(resoudreNomAgent(agentId));
            agentServices.add(resoudreServiceAgent(agentId));
        }

        List<LocalDate> dates = List.of(date);
        verifierAucunDoublon(agentIds, agentNoms, dates);

        BigDecimal montantTotal = TicketRestaurant.montantParJour()
                .multiply(BigDecimal.valueOf(agentIds.size()));

        TicketRestaurant ticket = TicketRestaurant.builder()
                .motifId(motif.getId())
                .motifLibelle(motif.getLibelle())
                .dates(dates)
                .dateDebut(date)
                .dateFin(date)
                .agentIds(agentIds)
                .agentNoms(agentNoms)
                .agentServices(agentServices)
                .nombreJours(1)
                .montantTotal(montantTotal)
                .statut(TicketRestaurant.Statut.EN_ATTENTE)
                .creePar(createur.getLogin())
                .creeParNom(nomComplet(createur))
                .dateCreation(LocalDateTime.now())
                .build();

        return ticketRepo.save(ticket);
    }

    // Aucun agent ne peut avoir deux tickets le même jour : refuse si une date cochée figure déjà
    // sur une demande non rejetée (en attente ou validée) concernant l'un des agents choisis.
    private void verifierAucunDoublon(List<String> agentIds, List<String> agentNoms, List<LocalDate> dates) {
        for (TicketRestaurant existant : ticketRepo.findByStatutNot(TicketRestaurant.Statut.REJETEE)) {
            if (existant.getDates() == null || existant.getAgentIds() == null) continue;
            for (int i = 0; i < agentIds.size(); i++) {
                if (!existant.getAgentIds().contains(agentIds.get(i))) continue;
                for (LocalDate d : dates) {
                    if (existant.getDates().contains(d)) {
                        throw new RuntimeException(agentNoms.get(i) + " a déjà un ticket restaurant le "
                                + d.format(FORMAT_DATE) + " (demande de " + existant.getCreeParNom() + ")");
                    }
                }
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // VALIDATION (Directeur)
    // ═══════════════════════════════════════════════════════════════
    public TicketRestaurant valider(String id) {
        TicketRestaurant ticket = getById(id);
        if (ticket.getStatut() != TicketRestaurant.Statut.EN_ATTENTE)
            throw new RuntimeException("Cette demande n'est plus en attente de validation");

        User directeur = userRepository.findByLogin(getUsername())
                .orElseThrow(() -> new RuntimeException("Utilisateur introuvable"));

        ticket.setValidationDirecteur(true);
        ticket.setValidateurDirecteur(directeur.getLogin());
        ticket.setValidateurDirecteurNom(nomComplet(directeur));
        ticket.setDateValidationDirecteur(LocalDateTime.now());
        ticket.setStatut(TicketRestaurant.Statut.VALIDEE);

        // Ne fait plus l'objet d'un décaissement individuel ici : les tickets validés
        // s'accumulent sans expressionBesoinId jusqu'au regroupement mensuel automatique
        // (cf. regrouperMoisEcoules()), qui produit une seule expression de besoin par mois
        // plutôt qu'une par journée.
        return ticketRepo.save(ticket);
    }

    // ═══════════════════════════════════════════════════════════════
    // REGROUPEMENT MENSUEL (job planifié, cf. TicketRestaurantMoisScheduler)
    // ═══════════════════════════════════════════════════════════════
    // Regroupe, pour chaque mois déjà terminé, tous les tickets validés pas encore rattachés à
    // une expression de besoin en une seule EB (donc un seul décaissement) — jamais le mois en
    // cours, pas encore terminé. Un ticket validé en retard (après le passage du job pour son
    // mois) est repris automatiquement au prochain passage, puisqu'il reste sans
    // expressionBesoinId tant qu'il n'a pas été inclus dans un regroupement.
    public void regrouperMoisEcoules() {
        List<TicketRestaurant> enAttenteDeRegroupement = ticketRepo.findByStatutAndExpressionBesoinIdIsNull(TicketRestaurant.Statut.VALIDEE);
        if (enAttenteDeRegroupement.isEmpty()) return;

        java.time.YearMonth moisCourant = java.time.YearMonth.now();
        Map<java.time.YearMonth, List<TicketRestaurant>> parMois = enAttenteDeRegroupement.stream()
                .filter(t -> t.getDateDebut() != null)
                .filter(t -> java.time.YearMonth.from(t.getDateDebut()).isBefore(moisCourant))
                .collect(Collectors.groupingBy(t -> java.time.YearMonth.from(t.getDateDebut())));

        for (Map.Entry<java.time.YearMonth, List<TicketRestaurant>> entry : parMois.entrySet()) {
            regrouperUnMois(entry.getKey(), entry.getValue());
        }
    }

    private static final java.time.format.DateTimeFormatter FORMAT_MOIS_ANNEE =
            java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale.FRENCH);

    private void regrouperUnMois(java.time.YearMonth mois, List<TicketRestaurant> tickets) {
        BigDecimal montantTotal = tickets.stream()
                .map(TicketRestaurant::getMontantTotal)
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        int quantiteTotale = tickets.stream()
                .mapToInt(t -> t.getNombreJours() * (t.getAgentIds() != null ? t.getAgentIds().size() : 0))
                .sum();

        ExpressionBesoin eb = ExpressionBesoin.builder()
                .motifId(motifTicketRestaurant().getId())
                .motifLibelle("Ticket restaurant")
                .montantInitial(montantTotal)
                .prixUnitaire(TicketRestaurant.montantParJour())
                .quantite(quantiteTotale)
                .requiertSatisfaction(false)
                .aFacturePreformat(false)
                .statut(ExpressionBesoin.Statut.VALIDEE)
                .beneficiaireNom("Tickets restaurant — " + mois.format(FORMAT_MOIS_ANNEE) + " — "
                        + tickets.size() + " ticket(s)")
                .beneficiaireMoiMeme(false)
                .validationDirecteur(true)
                .validateurDirecteur("SYSTEM")
                .validateurDirecteurNom("Regroupement automatique")
                .dateValidationDirecteur(LocalDateTime.now())
                .creePar("SYSTEM")
                .creeParNom("Regroupement automatique")
                .build();
        eb = expressionBesoinRepo.save(eb);

        for (TicketRestaurant ticket : tickets) {
            ticket.setExpressionBesoinId(eb.getId());
        }
        ticketRepo.saveAll(tickets);

        log.info("📦 Tickets restaurant regroupés pour {} : {} ticket(s), montant total {} FCFA (EB {})",
                mois.format(FORMAT_MOIS_ANNEE), tickets.size(), montantTotal, eb.getId());
    }

    public TicketRestaurant rejeter(String id, String motif) {
        TicketRestaurant ticket = getById(id);
        if (ticket.getStatut() != TicketRestaurant.Statut.EN_ATTENTE)
            throw new RuntimeException("Cette demande n'est plus en attente de validation");

        User rejetant = userRepository.findByLogin(getUsername())
                .orElseThrow(() -> new RuntimeException("Utilisateur introuvable"));

        ticket.setStatut(TicketRestaurant.Statut.REJETEE);
        ticket.setMotifRejet(motif);
        ticket.setRejetePar(rejetant.getLogin());
        ticket.setRejeteParNom(nomComplet(rejetant));
        ticket.setDateRejet(LocalDateTime.now());
        return ticketRepo.save(ticket);
    }

    // ═══════════════════════════════════════════════════════════════
    // LECTURE
    // ═══════════════════════════════════════════════════════════════
    public TicketRestaurant getById(String id) {
        return ticketRepo.findById(id)
                .orElseThrow(() -> new RuntimeException("Demande de tickets restaurant introuvable : " + id));
    }

    public List<TicketRestaurant> getMesTickets() {
        return ticketRepo.findByCreeParOrderByDateCreationDesc(getUsername());
    }

    public List<TicketRestaurant> getAValider() {
        return ticketRepo.findByStatutOrderByDateCreationDesc(TicketRestaurant.Statut.EN_ATTENTE);
    }

    public List<TicketRestaurant> getToutes() {
        return ticketRepo.findAllByOrderByDateCreationDesc();
    }

    // ═══════════════════════════════════════════════════════════════
    // MOTIFS (liste déroulante à la création) — liste propre au ticket restaurant
    // ═══════════════════════════════════════════════════════════════
    // Un compte ne voit, à la création, que les motifs sans rôle assigné (visibles de tous) ou
    // dont l'un des rôles correspond à son profil/droits supplémentaires — sauf Admin/Directeur,
    // qui supervisent l'ensemble et voient toujours tout.
    public List<MotifTicketRestaurant> getMotifs() {
        if (hasAuthority("ADMIN") || hasAuthority("DIRECTEUR") || hasAuthority("ASSISTANTE_DIRECTEUR")) {
            return motifTicketRestaurantRepository.findByActifTrueOrderByLibelleAsc();
        }
        java.util.Set<String> mesRoles = SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .map(a -> a.getAuthority())
                .collect(java.util.stream.Collectors.toSet());
        return motifTicketRestaurantRepository.findByActifTrueOrderByLibelleAsc().stream()
                .filter(m -> m.getRoles() == null || m.getRoles().isEmpty()
                        || m.getRoles().stream().anyMatch(mesRoles::contains))
                .toList();
    }

    public List<MotifTicketRestaurant> getAllMotifs() {
        return motifTicketRestaurantRepository.findByOrderByLibelleAsc();
    }

    public MotifTicketRestaurant creerMotif(String libelle, List<String> roles) {
        return motifTicketRestaurantRepository.save(MotifTicketRestaurant.builder().libelle(libelle).roles(roles).actif(true).build());
    }

    public MotifTicketRestaurant modifierMotif(String id, String libelle, boolean actif, List<String> roles) {
        MotifTicketRestaurant motif = motifTicketRestaurantRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Motif introuvable"));
        motif.setLibelle(libelle);
        motif.setActif(actif);
        motif.setRoles(roles);
        return motifTicketRestaurantRepository.save(motif);
    }

    public void supprimerMotif(String id) {
        motifTicketRestaurantRepository.findById(id).ifPresent(m -> { m.setActif(false); motifTicketRestaurantRepository.save(m); });
    }

    // ── Utilitaires ──
    private Personnel resoudrePersonnel(String agentId) {
        return personnelRepository.findById(agentId)
                .orElseThrow(() -> new RuntimeException("Agent introuvable : " + agentId));
    }

    private String resoudreNomAgent(String agentId) {
        Personnel p = resoudrePersonnel(agentId);
        String nom = ((p.getFirstname() != null ? p.getFirstname() : "") + " "
                + (p.getLastname() != null ? p.getLastname() : "")).trim();
        return nom.isEmpty() ? "—" : nom;
    }

    private String resoudreServiceAgent(String agentId) {
        Personnel p = resoudrePersonnel(agentId);
        if (p.getDivision() == null || p.getDivision().getLibelle() == null) return "—";
        return p.getDivision().getLibelle();
    }

    private com.officedubac.project.caisseAvance.Motif motifTicketRestaurant() {
        return motifRepository.findFirstByLibelleAndSystemeTrue("Ticket restaurant")
                .orElseGet(() -> motifRepository.save(com.officedubac.project.caisseAvance.Motif.builder()
                        .libelle("Ticket restaurant").actif(true).systeme(true).build()));
    }

    private String nomComplet(User u) {
        if (u.getPersonnel() == null) return u.getLogin();
        String nom = (u.getPersonnel().getFirstname() + " " + u.getPersonnel().getLastname()).trim();
        return nom.isEmpty() ? u.getLogin() : nom;
    }

    private boolean hasAuthority(String authority) {
        return SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals(authority));
    }

    private String getUsername() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }
}
