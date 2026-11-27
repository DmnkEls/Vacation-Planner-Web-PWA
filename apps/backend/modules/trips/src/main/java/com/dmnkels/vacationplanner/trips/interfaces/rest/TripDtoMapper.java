package com.dmnkels.vacationplanner.trips.interfaces.rest;

import com.dmnkels.vacationplanner.trips.domain.PaymentTerms;
import com.dmnkels.vacationplanner.trips.domain.PeriodOption;
import com.dmnkels.vacationplanner.trips.domain.Trip;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

/**
 * MapStruct-Mapper Domain ↔ REST-DTO. Spring-Komponente (defaultComponentModel=spring
 * via Compiler-Arg). Nested PaymentTerms → PaymentTermsDto wird automatisch gemappt.
 */
@Mapper
public interface TripDtoMapper {

    @Mapping(target = "periods", source = "periodOptions")
    TripResponse toResponse(Trip trip);

    List<TripResponse> toResponseList(List<Trip> trips);

    TripPeriodOptionResponse toPeriodResponse(PeriodOption option);

    PaymentTermsDto toPaymentTermsDto(PaymentTerms terms);
}
