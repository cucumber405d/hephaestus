package de.ibikus.appa.hephaestus.advisor.assistant.adapter.in.web;

import de.ibikus.appa.hephaestus.advisor.assistant.application.service.ProposalService;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.BasketLine;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** The button a person presses. */
@RestController
class ProposalsController {

    record Basket(List<BasketLine> items) {}

    private final ProposalService proposals;

    ProposalsController(ProposalService proposals) {
        this.proposals = proposals;
    }

    @PostMapping("/api/proposals/{id}/confirm")
    Basket confirm(@PathVariable UUID id) {
        return new Basket(proposals.confirm(id));
    }
}
