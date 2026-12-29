# Requirements

Test the app against this page. If the app behaves differently, you have found a bug. All times are India time.

## 1. Accounts

| ID | Rule |
|---|---|
| ACC-1 | To register, a person needs a full name (up to 120 characters), a valid email and a password. The mobile number is optional. |
| ACC-2 | A password has 8 to 72 characters, with at least one letter and one number. |
| ACC-3 | A mobile number has 10 digits and starts with 6, 7, 8 or 9. |
| ACC-4 | One email can have only one account. Capital letters make no difference. |
| ACC-5 | After 5 wrong passwords in a row, the account is locked for 15 minutes, even for the right password. A successful sign-in sets the count back to 0. |
| ACC-6 | A sign-in lasts 2 hours. |
| ACC-7 | Customers cannot open the organiser, admin or gate pages. Organisers open only their own page. Gate staff open only the gate page. Admins open the admin and gate pages. |

## 2. Finding events

| ID | Rule |
|---|---|
| EVT-1 | Only approved events with a future show are listed. |
| EVT-2 | Search looks in the event title and venue name. Capital letters make no difference. |
| EVT-3 | Search, city, category and date work together: an event must match all of them. |
| EVT-4 | Events can be sorted by soonest, lowest price, highest price or title. The price is the Silver price. |
| EVT-5 | Eight events are shown on a page. |
| EVT-6 | When every seat of every future show is sold, the event says "Sold out". |

## 3. Seats

| ID | Rule |
|---|---|
| SEA-1 | Each show has 140 seats: rows A to H, J and K, with 14 in each. A and B are Premium, C to F are Gold, G to K are Silver. |
| SEA-2 | One booking has 1 to 6 seats. |
| SEA-3 | "Continue to payment" holds the seats for 5 minutes. Nobody else can choose them in that time. |
| SEA-4 | If any chosen seat is taken, none of them is held and the page names the seats that were taken. |
| SEA-5 | When two people ask for one seat at the same moment, only one gets it. |
| SEA-6 | The seat map changes without a refresh when someone else holds, buys or frees a seat. |
| SEA-7 | A new hold for the same show replaces that customer's earlier hold. |
| SEA-8 | When the time runs out, the seats are free again and the booking becomes "Expired". |
| SEA-9 | A seat of a show is never sold twice. |
| SEA-10 | The seat map loads within 1 second. |

## 4. Price and coupons

| ID | Rule |
|---|---|
| PRI-1 | Total = seat prices − discount + booking fee. The fee is ₹30 for each seat. |
| PRI-2 | A discount applies to the seat prices only, never to the fee, and is never more than the seat total. |
| PRI-3 | One booking can have one coupon. Capital letters make no difference. |
| PRI-4 | A coupon works only between its start and end, above its smallest seat total, and until its uses run out. |
| PRI-5 | A use is counted when the booking is paid, not when the code is entered. |

| Sample coupon | Discount | Condition |
|---|---|---|
| FIRST10 | 10%, up to ₹300 | None |
| FLAT200 | ₹200 | Seats worth ₹1,500 or more |
| EXPIRED20 | 20% | Ended yesterday |
| NEXTWEEK | 15% | Starts in 7 days |
| LASTONE | ₹100 | One use left |
| USEDUP | ₹100 | No uses left |

## 5. Payment

| ID | Rule |
|---|---|
| PAY-1 | A successful payment confirms the booking, shows the QR ticket and sends an email with the PDF ticket. |
| PAY-2 | After a declined payment the seats stay held, and the customer can try again until the time runs out. |
| PAY-3 | One attempt never charges twice, whatever the number of clicks or repeats. |
| PAY-4 | If the payment service does not answer, the customer cannot pay again until the first payment is settled. |
| PAY-5 | If a late payment arrives while the seats are held, the booking is confirmed. |
| PAY-6 | If it arrives after the time ran out, the full amount including the fee is refunded. |
| PAY-7 | If the payment service reports the same payment twice, the second report changes nothing. |

## 6. Cancellation and refunds

| ID | Rule |
|---|---|
| REF-1 | More than 24 hours before the show, the refund is 100% of what was paid for the seats. |
| REF-2 | From exactly 24 hours to exactly 4 hours before, it is 50%. |
| REF-3 | Less than 4 hours before, there is no refund, but the customer can still cancel. |
| REF-4 | The booking fee is not refunded. |
| REF-5 | The customer sees the refund before confirming. |
| REF-6 | Cancelled seats can be bought by others straight away. |
| REF-7 | A booking cannot be cancelled twice, after its ticket was used, or after the show started. |
| REF-8 | The status goes from "Cancelled" to "Refunded" a few seconds later, when the money is sent. |

## 7. Tickets and the gate

| ID | Rule |
|---|---|
| TIC-1 | Only a confirmed booking has a QR code and a PDF. |
| TIC-2 | Customers can see only their own bookings. Someone else's booking looks as if it does not exist. |
| TIC-3 | A ticket lets people in once. A second scan says "Already used". |
| TIC-4 | A cancelled ticket, a ticket for another show and a made-up code are each refused with their own message. |

## 8. Organisers and admins

| ID | Rule |
|---|---|
| ORG-1 | An event needs a title, category, language, description, venue, length (15 to 600 minutes), minimum age (0 to 21), three prices (₹1 to ₹1,00,000) and 1 to 20 shows. |
| ORG-2 | Shows must be in the future, and two shows of one event cannot start at the same time. |
| ORG-3 | Premium costs at least as much as Gold, and Gold at least as much as Silver. |
| ORG-4 | A new event is "Pending" and hidden from customers until an admin approves it. |
| ORG-5 | Organisers see only their own events. |
| ADM-1 | An admin must give a reason to reject an event. An event can be reviewed once. |
| ADM-2 | An admin can find bookings by booking ID or email, and add coupons. |
| ADM-3 | "Payments less refunds" equals successful payments minus all refunds, sent or on their way. |
