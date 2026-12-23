// Vertragsprüfung zur Compile-Zeit: Jedes Feld unserer handgeschriebenen DTOs (client.ts) muss in der
// OpenAPI-Beschreibung des Backends existieren (schema.d.ts, erzeugt aus apps/backend/openapi.json).
// Benennt oder entfernt das Backend ein Feld, schlägt `vue-tsc` (CI-Frontend-Build) hier fehl.
// Nur Typen – es landet nichts im Bundle.
import type { components } from './schema';
import type {
  BalanceDto, ExpenseDto, HolidayDto, InvitationDto, MeDto, PackingItemDto, ParticipantDto,
  AccommodationOptionDto, AccommodationOptionInput, ActivityDto, ActivityInput, AirportDto, RouteCostDto, RouteDto, RouteInput,
  RoutePlaceDto, RoutePlaceInput, SavingsPlanDto, SettlementDto, StayDetailsDto, StayDetailsInput, TripDto, TripInput, TripPeriodDto,
  TripUpdateInput,
  BudgetDto, CategoryTotalsDto, CostItemDto, CostItemInput, CostSplitDto, CostSplitPersonDto, PaymentDto, TotalsDto,
  TransferDto,
  DirectRideDto,
  DirectRidesDto,
  PackingTemplateDto, PackingTemplateItemDto, PackingTemplateSettingsDto,
  DeadlineDto, DeadlineOverviewDto, DeadlinesDto, TripDeadlinesDto,
} from './client';

type S = components['schemas'];
type Assert<T extends true> = T;
/** true, wenn alle Schlüssel von A auch in B vorkommen. */
type KeysIn<A, B> = [Exclude<keyof A, keyof B>] extends [never] ? true : false;

export type ApiContract = [
  Assert<KeysIn<TripDto, S['TripResponse']>>,
  Assert<KeysIn<TripPeriodDto, S['TripPeriodOptionResponse']>>,
  Assert<KeysIn<HolidayDto, S['HolidayResponse']>>,
  Assert<KeysIn<TripInput, S['TripCreateRequest'] & S['TripUpdateRequest']>>,
  Assert<KeysIn<TripUpdateInput, S['TripUpdateRequest']>>,
  Assert<KeysIn<SavingsPlanDto, S['SavingsPlanResponse']>>,
  Assert<KeysIn<MeDto, S['MeResponse']>>,
  Assert<KeysIn<ParticipantDto, S['ParticipantResponse']>>,
  Assert<KeysIn<ExpenseDto, S['ExpenseResponse']>>,
  Assert<KeysIn<BalanceDto, S['BalanceResponse']>>,
  Assert<KeysIn<SettlementDto, S['SettlementResponse']>>,
  Assert<KeysIn<PackingItemDto, S['PackingItemResponse']>>,
  Assert<KeysIn<InvitationDto, S['InvitationResponse']>>,
  Assert<KeysIn<AccommodationOptionDto, S['AccommodationOptionResponse']>>,
  Assert<KeysIn<AccommodationOptionInput, S['AccommodationOptionRequest']>>,
  Assert<KeysIn<StayDetailsDto, S['StayDetailsResponse']>>,
  Assert<KeysIn<StayDetailsInput, S['StayDetailsRequest']>>,
  Assert<KeysIn<RouteDto, S['RouteResponse']>>,
  Assert<KeysIn<RoutePlaceDto, S['RoutePlaceResponse']>>,
  Assert<KeysIn<RouteCostDto, S['RouteCostResponse']>>,
  Assert<KeysIn<AirportDto, S['AirportResponse']>>,
  Assert<KeysIn<RouteInput, S['RouteRequest']>>,
  Assert<KeysIn<RoutePlaceInput, S['RoutePlaceRequest']>>,
  Assert<KeysIn<ActivityDto, S['ActivityResponse']>>,
  Assert<KeysIn<ActivityInput, S['ActivityRequest']>>,
  // Kosten je Buchung (#26)
  Assert<KeysIn<BudgetDto, S['BudgetResponse']>>,
  Assert<KeysIn<CostItemDto, S['CostItemResponse']>>,
  Assert<KeysIn<PaymentDto, S['PaymentResponse']>>,
  Assert<KeysIn<TotalsDto, S['TotalsResponse']>>,
  Assert<KeysIn<CategoryTotalsDto, S['CategoryTotalsResponse']>>,
  Assert<KeysIn<CostItemInput, S['CostItemRequest']>>,
  // Fristenliste (#22)
  Assert<KeysIn<DeadlineDto, S['DeadlineResponse']>>,
  Assert<KeysIn<DeadlinesDto, S['DeadlinesResponse']>>,
  Assert<KeysIn<DeadlineOverviewDto, S['DeadlineOverviewResponse']>>,
  Assert<KeysIn<TripDeadlinesDto, S['TripDeadlinesResponse']>>,
  // Kosten verteilen (#27)
  Assert<KeysIn<CostSplitDto, S['CostSplitResponse']>>,
  Assert<KeysIn<CostSplitPersonDto, S['PersonResponse']>>,
  Assert<KeysIn<TransferDto, S['TransferResponse']>>,
  // Direktfahrten (#17)
  Assert<KeysIn<DirectRidesDto, S['DirectRides']>>,
  Assert<KeysIn<DirectRideDto, S['Ride']>>,
  // Packlisten-Vorlagen (#50)
  Assert<KeysIn<PackingTemplateDto, S['PackingTemplateResponse']>>,
  Assert<KeysIn<PackingTemplateItemDto, S['PackingTemplateItemResponse']>>,
  Assert<KeysIn<PackingTemplateSettingsDto, S['PackingTemplateSettingsResponse']>>,
];
