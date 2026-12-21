/** Questions for the home page FAQ and the /faq page. Plain answers that match how the site and app work today. */
export interface FaqTopic { key: string; title: string; items: { q: string; a: string }[] }

export const FAQ: FaqTopic[] = [
  {
    key: 'bus', title: 'Bus booking', items: [
      { q: 'How do I book a bus ticket?', a: 'Enter From, To and the date, pick a bus, choose seats on the seat map, add passenger names and pay. Your ticket with a QR code is in My trips, and you can share it as a PDF or on WhatsApp.' },
      { q: 'Do I need to print the ticket?', a: 'No. Show the QR code on your phone to the bus staff. One QR covers all seats of a booking.' },
      { q: 'Can a woman passenger sit next to another woman?', a: 'Yes. Add the passenger gender when you book; the seat map shows which booked seats are taken by women, so you can pick a seat that suits you.' },
      { q: 'Can I book for my family in one booking?', a: 'Yes. Pick several seats and add each passenger. You get one booking with one QR for all seats.' },
      { q: 'How do I see where my bus is now?', a: 'Open the booking in My trips. When the bus staff share the bus location, you see the bus on the map and can share the live link.' },
    ],
  },
  {
    key: 'refund', title: 'Cancel & refund', items: [
      { q: 'How do I cancel a bus ticket?', a: 'Open the booking in My trips and tap Cancel. You can cancel all seats or only some. The refund amount is shown before you confirm.' },
      { q: 'How much refund will I get?', a: 'It depends on how many hours are left before the bus starts. See the Cancellation & Refund Policy page for the current table.' },
      { q: 'What if the travels cancel the bus?', a: 'Every confirmed ticket gets a 100% refund automatically.' },
      { q: 'When will the money reach me?', a: 'Refunds go back to the same UPI, card or bank account. The policy page shows how many working days it usually takes.' },
    ],
  },
  {
    key: 'pay', title: 'Payments', items: [
      { q: 'Which payment methods can I use?', a: 'The methods shown on the payment screen, such as UPI, cards and net banking.' },
      { q: 'Money was taken but no ticket came. What do I do?', a: 'Wait a few minutes and check My trips. If there is still no ticket, raise a ticket in Help & support with the payment reference. A failed booking is refunded.' },
      { q: 'How do I use a coupon code?', a: 'Copy a code from Offers on the home page and enter it on the payment screen. The discount is shown before you pay.' },
    ],
  },
  {
    key: 'friendly', title: 'FriendlyRide', items: [
      { q: 'What is FriendlyRide?', a: 'Shared car seats between cities. A verified driver going your way offers seats; you book a seat and share the trip.' },
      { q: 'Is it safe?', a: 'Drivers are verified, you can see ratings, share your trip live with family and use SOS in the app.' },
    ],
  },
  {
    key: 'local', title: 'LocalRide', items: [
      { q: 'What is LocalRide?', a: 'Bike, Auto or Cab rides inside your city. You see the fare for all three before you book.' },
      { q: 'Is there a cancellation fee?', a: 'Cancelling is free until a driver accepts, and for a short time after that. Later, a small fee set for your city may apply; it goes to the driver who was on the way.' },
    ],
  },
  {
    key: 'account', title: 'Account', items: [
      { q: 'Do I need an account to search?', a: 'No. You can search and look around freely. Sign in only when you book.' },
      { q: 'Can I use the same account on the app and website?', a: 'Yes. One account works on the website and the Android app; your trips show on both.' },
    ],
  },
];
