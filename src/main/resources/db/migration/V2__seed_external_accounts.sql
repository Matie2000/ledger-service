-- One EXTERNAL account per supported currency. It stands for the outside world:
-- deposits come from it, withdrawals go to it, and it is the only account allowed to go negative.
INSERT INTO accounts (owner_name, currency, balance, system_account, created_at)
VALUES ('EXTERNAL', 'USD', 0, TRUE, CURRENT_TIMESTAMP),
       ('EXTERNAL', 'EUR', 0, TRUE, CURRENT_TIMESTAMP),
       ('EXTERNAL', 'GBP', 0, TRUE, CURRENT_TIMESTAMP),
       ('EXTERNAL', 'CHF', 0, TRUE, CURRENT_TIMESTAMP),
       ('EXTERNAL', 'PLN', 0, TRUE, CURRENT_TIMESTAMP),
       ('EXTERNAL', 'UAH', 0, TRUE, CURRENT_TIMESTAMP);
