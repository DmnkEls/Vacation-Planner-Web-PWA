package com.dmnkels.vacationplanner.notifications.interfaces.rest;

import com.dmnkels.vacationplanner.common.security.CurrentUser;
import com.dmnkels.vacationplanner.notifications.application.PushService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.time.Instant;
import java.util.List;

/**
 * Web Push je Gerät (#28): öffentlicher Schlüssel der Anwendung, Gerät anmelden, abmelden, Liste der eigenen Geräte,
 * Testnachricht. Alles bezieht sich auf den angemeldeten Nutzer; Reisen kommen über die Einstellung je Reise dazu.
 */
@RestController
@RequestMapping("/api/v1/push")
public class PushController {

    private final PushService service;

    public PushController(PushService service) {
        this.service = service;
    }

    public record PushKeyResponse(String publicKey) {
    }

    /** {@code keys.p256dh} und {@code keys.auth} base64url, wie der Browser sie aus der Subscription liest. */
    public record PushSubscriptionRequest(String endpoint, PushSubscriptionKeys keys, String userAgent) {
        public record PushSubscriptionKeys(String p256dh, String auth) {
        }
    }

    public record PushSubscriptionResponse(String endpoint, String userAgent, Instant createdAt, Instant lastSuccessAt) {
    }

    public record PushRemovalRequest(String endpoint) {
    }

    public record TestPushResponse(int sent, int failed) {
    }

    @GetMapping("/key")
    public PushKeyResponse pushKey() {
        return new PushKeyResponse(service.key().publicKey());
    }

    @PutMapping("/subscriptions")
    public PushSubscriptionResponse registerPushSubscription(@RequestBody PushSubscriptionRequest request,
                                                             Principal principal) {
        return toResponse(service.register(CurrentUser.id(principal), new PushService.RegisterRequest(
                request.endpoint(), new PushService.RegisterRequest.Keys(
                        request.keys() == null ? null : request.keys().p256dh(),
                        request.keys() == null ? null : request.keys().auth()),
                request.userAgent())));
    }

    @DeleteMapping("/subscriptions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removePushSubscription(@RequestBody PushRemovalRequest request, Principal principal) {
        service.remove(CurrentUser.id(principal), request.endpoint());
    }

    @GetMapping("/subscriptions")
    public List<PushSubscriptionResponse> listPushSubscriptions(Principal principal) {
        return service.list(CurrentUser.id(principal)).stream().map(PushController::toResponse).toList();
    }

    /** Schickt eine Testnachricht an alle angemeldeten Geräte des Nutzers. */
    @PostMapping("/test")
    public TestPushResponse sendTestPush(Principal principal) {
        PushService.TestResult result = service.sendTest(CurrentUser.id(principal));
        return new TestPushResponse(result.sent(), result.failed());
    }

    private static PushSubscriptionResponse toResponse(PushService.SubscriptionView view) {
        return new PushSubscriptionResponse(view.endpoint(), view.userAgent(), view.createdAt(), view.lastSuccessAt());
    }
}
