package com.spottrack.platform.maintenance.application.queryservices;

import com.spottrack.platform.maintenance.domain.model.aggregates.TechnicalTicket;
import com.spottrack.platform.maintenance.domain.model.queries.GetAllTicketsQuery;
import com.spottrack.platform.maintenance.domain.model.valueobjects.TechnicalTicketId;

import java.util.List;
import java.util.Optional;

public interface TechnicalTicketQueryService {
    List<TechnicalTicket> handle(GetAllTicketsQuery query);

    Optional<TechnicalTicket> findById(TechnicalTicketId ticketId);
}
