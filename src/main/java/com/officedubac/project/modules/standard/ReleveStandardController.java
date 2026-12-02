package com.officedubac.project.modules.standard;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * PDF standard d'un relevé de notes, pour n'importe laquelle des 29 séries :
 * GET /api/v1/releves/{serie}/{id}/pdf (ex. /api/v1/releves/a1/66f…/pdf).
 * Contrairement aux routes propres à chaque série, celle-ci exige d'être connecté.
 */
@RestController
@RequestMapping("/api/v1/releves")
@RequiredArgsConstructor
public class ReleveStandardController {

    private final ReleveStandardPdfService pdfService;

    @GetMapping(value = "/{serie}/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> pdf(@PathVariable String serie, @PathVariable String id) {
        if (ReleveStandardRegistry.trouver(serie).isEmpty()) {
            return ResponseEntity.badRequest().build();
        }
        return pdfService.generer(serie, id)
                .map(pdf -> ResponseEntity.ok()
                        .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"releve-" + serie + "-" + id + ".pdf\"")
                        .contentType(MediaType.APPLICATION_PDF)
                        .body(pdf))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
