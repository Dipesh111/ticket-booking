# Answer key: stop here unless you want the answers

Switch on one bug at a time in the test tools, look for it, write a bug report, and only then compare it with this page.

.

.

.

.

.

.

.

.

.

.

.

.

.

.

.

| Bug | Level | What goes wrong | Breaks | How to see it |
|---|---|---|---|---|
| BUG-01 | Easy | The city is ignored when a category is chosen too | EVT-3 | Choose Music and Mumbai: events from other cities appear |
| BUG-02 | Easy | The two price sorts are swapped | EVT-4 | Sort by lowest price: the dearest event comes first |
| BUG-03 | Easy | The booking fee is charged once, not for each seat | PRI-1 | Hold 2 seats: the fee is ₹30, not ₹60 |
| BUG-04 | Easy | A password of 4 characters is accepted, even without a number | ACC-2 | Register with `abcd` |
| BUG-05 | Medium | 7 seats can be booked | SEA-2 | Choose 7 seats and continue. 8 seats are still refused |
| BUG-06 | Medium | Expired coupons work | PRI-4 | Apply EXPIRED20 |
| BUG-07 | Medium | The refund between 24 and 4 hours is 100%, not 50% | REF-2 | Cancel TKT-ASHA02 |
| BUG-08 | Medium | Cancelled seats stay sold | REF-6 | Cancel a booking, then open that show's seat map |
| BUG-09 | Medium | A ticket works more than once at the gate | TIC-3 | Check the same code twice |
| BUG-10 | Medium | The account never locks | ACC-5 | Enter 5 wrong passwords, then the right one |
| BUG-11 | Hard | Anyone signed in can read any booking by its id | TIC-2 | Copy the address of Asha's booking and open it as Ravi |
| BUG-12 | Hard | The same payment request charges again | PAY-3 | Send the payment call twice with one Idempotency-Key, then look at the payments |
| BUG-13 | Hard | Seats that are held or sold can be sold again through the API | SEA-3, SEA-4, SEA-5, SEA-9 | Hold and pay for one seat as two customers through the API |
| BUG-14 | Hard | The seat map takes about 2.5 seconds | SEA-10 | Measure the seats call |
| BUG-15 | Hard | A payment that arrives after the time ran out is not refunded | PAY-6 | Shorten the hold to 6 seconds, pay with "No answer", wait, then look for a refund |

Two checks in SQL that should return no rows:

```sql
-- One seat sold twice (BUG-13)
select show_id, seat_code, count(*) from booking_seats where active group by 1, 2 having count(*) > 1;

-- Money kept for a booking that ran out of time (BUG-15)
select b.reference from bookings b join payments p on p.booking_id = b.id and p.status = 'SUCCESS'
where b.status = 'EXPIRED' and not exists (select 1 from refunds r where r.payment_id = p.id);
```
