-- Subscription plan per workspace. Everyone starts on FREE; Stripe webhooks move a workspace between plans.
ALTER TABLE workspaces ADD COLUMN plan VARCHAR(20) NOT NULL DEFAULT 'FREE';
ALTER TABLE workspaces ADD COLUMN stripe_customer_id VARCHAR(64);
ALTER TABLE workspaces ADD COLUMN stripe_subscription_id VARCHAR(64);
CREATE UNIQUE INDEX idx_workspaces_stripe_customer ON workspaces(stripe_customer_id) WHERE stripe_customer_id IS NOT NULL;
