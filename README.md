# Baithak V2.4 — account-based access
See ACCOUNTS_SETUP.md for the additive migration and provider configuration.
Legacy mode stays active until BAITHAK_ACCOUNTS_V24=true; account mode uses a separate empty state row, verified Supabase user IDs, exact-ID lookup and durable mutual friendships. No server-side chat or voice history, no provider secrets in the client.
