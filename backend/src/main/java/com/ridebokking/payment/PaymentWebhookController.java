package com.ridebokking.payment;

import java.util.Map;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** Public endpoint for the payment provider's server; trust comes from the body signature, not from a login. */
@RestController
public class PaymentWebhookController {

    private final RazorpayWebhookService razorpay;

    public PaymentWebhookController(RazorpayWebhookService razorpay) {
        this.razorpay = razorpay;
    }

    @PostMapping("/api/public/payments/razorpay/webhook")
    public Map<String, Object> razorpay(@RequestBody String body,
                                        @RequestHeader(name = "X-Razorpay-Signature", required = false) String signature,
                                        @RequestHeader(name = "X-Razorpay-Event-Id", required = false) String eventId) {
        return razorpay.handle(body, signature, eventId);
    }
}
