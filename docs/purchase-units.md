# Purchase Units

Inventory and sale quantities are always pieces (PC).

Each purchase row records a purchase unit (PC, CTN or SET), the number of
pieces per purchase unit, quantity of purchase units, and price per purchase
unit excluding VAT. PC always contains exactly one piece. CTN and SET require
a positive whole pack size, up to 1,000,000 pieces.

Example: 2 CTN, 12 PC/CTN, 120.00/CTN adds 24 pieces, costs 10.0000/PC,
and has a subtotal of 240.00. VAT applies to the package subtotal. A return
of 1 CTN removes 12 pieces; editing reverses the original piece quantity.

The sale screen shows the latest purchase's package cost and piece cost for
the selected warehouse. These are cost references, not selling prices;
customer pricing and manual selling prices are unchanged. Purchase returns
and detail quantities remain expressed in the original purchase unit.

AI extraction reads printed units and pack sizes. Missing units or pack
sizes must be entered manually before saving. Dimensions are not pack sizes.
Historical purchases with null unit metadata are interpreted as PC with one
piece per unit; no historical quantities or prices are recalculated.

## Deployment

Restart the application to apply the existing Hibernate `ddl-auto: update`
configuration. Verify the new nullable `purchase_order_lines.purchase_unit`
(varchar(3)) and `pieces_per_unit` (integer) columns. The
`product_stocks.cost_price` column uses four decimal places to retain
converted piece costs. Back up and review schema updates before production
deployment. For a manually managed MySQL schema, the required changes are:

```sql
ALTER TABLE purchase_order_lines ADD COLUMN purchase_unit VARCHAR(3) NULL;
ALTER TABLE purchase_order_lines ADD COLUMN pieces_per_unit INT NULL;
ALTER TABLE product_stocks MODIFY COLUMN cost_price DECIMAL(19,4) NULL;
```

Run manual SQL only if these columns have not already been added by Hibernate.
