-- Sync inserts the ack as PENDING, then sets the result inside the same transaction.
-- The original check refused PENDING, so every push failed.
ALTER TABLE mutation_ack DROP CONSTRAINT mutation_ack_result_check;
ALTER TABLE mutation_ack ADD CONSTRAINT mutation_ack_result_check
    CHECK (result IN ('PENDING', 'APPLIED', 'DUPLICATE', 'CONFLICT', 'REJECTED'));
