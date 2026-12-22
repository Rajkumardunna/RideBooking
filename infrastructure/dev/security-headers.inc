# Security headers for the RideBooking static web apps (admin, operator, customer).
# Included in every location: nginx drops server-level add_header lines in a location that has its own add_header.
# ${RB_API_ORIGIN} is filled in when the container starts (nginx image template step) from the build's VITE_API_BASE.
add_header Content-Security-Policy "default-src 'self'; script-src 'self' https://checkout.razorpay.com; connect-src 'self' ${RB_API_ORIGIN} https://*.razorpay.com; img-src 'self' data: blob: ${RB_API_ORIGIN} https://i.ytimg.com https://tile.openstreetmap.org https://*.razorpay.com; style-src 'self' 'unsafe-inline'; font-src 'self' data:; frame-src https://*.razorpay.com https://www.youtube-nocookie.com; media-src 'self' blob: ${RB_API_ORIGIN}; object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'" always;
add_header X-Content-Type-Options "nosniff" always;
add_header X-Frame-Options "DENY" always;
add_header Referrer-Policy "strict-origin-when-cross-origin" always;
add_header Permissions-Policy "geolocation=(self), camera=(), microphone=(), payment=(self \"https://checkout.razorpay.com\" \"https://api.razorpay.com\")" always;
add_header Strict-Transport-Security "max-age=31536000" always;
