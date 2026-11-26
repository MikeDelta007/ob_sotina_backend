package com.officedubac.project.personnel;

import com.officedubac.project.models.User;
import com.officedubac.project.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

// Migration au démarrage : un compte créé en copiant directement une fiche Personnel (au lieu de
// passer par le flux normal qui renseigne personnelId) garde une copie embarquée complète
// (User.personnel) mais sans jamais lier personnelId — tout ce qui en dépend (ex.
// DemandeAbsenceService.statutDepart) finit par interroger avec un id null, ce qui casse dès
// qu'un deuxième compte est dans le même cas ("non unique result"). On relie ici chaque compte
// non lié à sa fiche Personnel réelle par matricule (identifiant stable et unique), quand la
// copie embarquée en porte un — idempotent, sans effet une fois tous les comptes liés.
@Slf4j
@Component
@Order(5)
@RequiredArgsConstructor
public class PersonnelIdLinkMigration implements CommandLineRunner {

    private final UserRepository userRepository;
    private final PersonnelRepository personnelRepo;

    @Override
    public void run(String... args) {
        List<User> aLier = userRepository.findAll().stream()
                .filter(u -> u.getPersonnelId() == null)
                .filter(u -> u.getPersonnel() != null && notBlank(u.getPersonnel().getMatricule()))
                .toList();
        if (aLier.isEmpty()) return;

        Map<String, Personnel> parMatricule = personnelRepo.findAll().stream()
                .filter(p -> notBlank(p.getMatricule()))
                .collect(Collectors.toMap(Personnel::getMatricule, Function.identity(), (a, b) -> a));

        int lies = 0;
        for (User u : aLier) {
            Personnel trouve = parMatricule.get(u.getPersonnel().getMatricule());
            if (trouve == null) continue;
            u.setPersonnelId(trouve.getId());
            u.setPersonnel(trouve);
            userRepository.save(u);
            lies++;
        }
        if (lies > 0) {
            log.info("🔗 {} compte(s) lié(s) à leur fiche personnel (par matricule) au démarrage", lies);
        }
    }

    private boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
