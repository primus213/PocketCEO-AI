-- PocketCEO AI Supabase PostgreSQL Schema & Row-Level Security
-- Run this in your Supabase SQL Editor (https://supabase.com/dashboard/project/dhoswjxhgudhcvxnthwb/sql)

create table if not exists public.pocketceo_profiles (
    user_id text primary key,
    owner_name text not null default '',
    business_name text not null default 'My Business',
    industry text not null default 'General Commerce',
    currency_symbol text not null default '$',
    tax_rate_percent double precision not null default 15,
    monthly_goal double precision not null default 10000,
    subscription_tier text not null default 'FREE',
    email text,
    updated_at timestamptz not null default now()
);

create table if not exists public.pocketceo_events (
    id uuid primary key default gen_random_uuid(),
    user_id text not null,
    event_type text not null,
    summary text not null,
    created_at timestamptz not null default now()
);

create table if not exists public.pocketceo_transactions (
    id text primary key,
    user_id text not null,
    wallet_id text,
    title text not null,
    tx_type text not null,
    category text not null,
    amount double precision not null default 0,
    status text not null,
    counterparty text,
    notes text,
    updated_at timestamptz not null default now()
);

create table if not exists public.pocketceo_products (
    id text primary key,
    user_id text not null,
    name text not null,
    sku text not null,
    category text not null,
    supplier text not null default '',
    warehouse text not null default 'Main',
    cost_price double precision not null default 0,
    sell_price double precision not null default 0,
    stock_qty bigint not null default 0,
    low_stock_threshold bigint not null default 5,
    updated_at timestamptz not null default now()
);

alter table public.pocketceo_profiles enable row level security;
alter table public.pocketceo_events enable row level security;
alter table public.pocketceo_transactions enable row level security;
alter table public.pocketceo_products enable row level security;

create policy "pocketceo_profiles_own" on public.pocketceo_profiles
    for all using (auth.uid()::text = user_id)
    with check (auth.uid()::text = user_id);

create policy "pocketceo_events_insert_own" on public.pocketceo_events
    for insert with check (auth.uid()::text = user_id);

create policy "pocketceo_events_select_own" on public.pocketceo_events
    for select using (auth.uid()::text = user_id);

create policy "pocketceo_transactions_own" on public.pocketceo_transactions
    for all using (auth.uid()::text = user_id)
    with check (auth.uid()::text = user_id);

create policy "pocketceo_products_own" on public.pocketceo_products
    for all using (auth.uid()::text = user_id)
    with check (auth.uid()::text = user_id);

-- Workspaces & Wallets
create table if not exists public.pocketceo_workspaces (
    id text primary key,
    user_id text not null,
    name text not null,
    workspace_kind text not null default 'DOMESTIC',
    categories text not null default '',
    max_wallets integer not null default 2,
    created_at_millis bigint not null default 0,
    updated_at timestamptz not null default now()
);

create table if not exists public.pocketceo_wallets (
    id text primary key,
    user_id text not null,
    workspace_id text not null,
    name text not null,
    wallet_type text not null default 'BUSINESS',
    country_code text not null default 'US',
    country_name text not null default 'United States',
    currency_code text not null default 'USD',
    currency_symbol text not null default '$',
    opening_capital double precision not null default 0,
    opening_income double precision not null default 0,
    opening_expenses double precision not null default 0,
    target_reserve double precision not null default 0,
    closing_cycle_days integer not null default 30,
    cycle_start_millis bigint not null default 0,
    created_at_millis bigint not null default 0,
    updated_at timestamptz not null default now()
);

create table if not exists public.pocketceo_wallet_todos (
    id text primary key,
    user_id text not null,
    workspace_id text not null,
    wallet_id text not null,
    week_number integer not null default 1,
    title text not null,
    suggestion text not null default '',
    category text not null default 'General',
    status text not null default 'PENDING',
    created_at_millis bigint not null default 0,
    updated_at timestamptz not null default now()
);

-- Admin-granted Subscriptions (managed by traxxiontech@gmail.com via Web Admin Console)
create table if not exists public.pocketceo_subscriptions (
    email text primary key,
    user_id text,
    full_name text not null default '',
    tier text not null default 'FREE',
    billing_cycle text not null default 'MONTHLY',
    starts_at_millis bigint not null default 0,
    expires_at_millis bigint not null default 0,
    status text not null default 'ACTIVE',
    granted_by text not null default 'traxxiontech@gmail.com',
    notes text not null default '',
    updated_at timestamptz not null default now()
);

alter table public.pocketceo_workspaces enable row level security;
alter table public.pocketceo_wallets enable row level security;
alter table public.pocketceo_wallet_todos enable row level security;
alter table public.pocketceo_subscriptions enable row level security;

create policy "pocketceo_workspaces_own" on public.pocketceo_workspaces
    for all using (auth.uid()::text = user_id)
    with check (auth.uid()::text = user_id);

create policy "pocketceo_wallets_own" on public.pocketceo_wallets
    for all using (auth.uid()::text = user_id)
    with check (auth.uid()::text = user_id);

create policy "pocketceo_wallet_todos_own" on public.pocketceo_wallet_todos
    for all using (auth.uid()::text = user_id)
    with check (auth.uid()::text = user_id);

create policy "pocketceo_subscriptions_select_own_or_admin" on public.pocketceo_subscriptions
    for select using (
        lower(coalesce(auth.jwt() ->> 'email', '')) = 'traxxiontech@gmail.com'
        or lower(email) = lower(coalesce(auth.jwt() ->> 'email', ''))
        or auth.uid()::text = user_id
    );

create policy "pocketceo_subscriptions_admin_write" on public.pocketceo_subscriptions
    for all using (
        lower(coalesce(auth.jwt() ->> 'email', '')) = 'traxxiontech@gmail.com'
    )
    with check (
        lower(coalesce(auth.jwt() ->> 'email', '')) = 'traxxiontech@gmail.com'
    );

-- Chat History, Customers, Employees & Alerts for Full History Store & Restore
create table if not exists public.pocketceo_chat_messages (
    id text primary key,
    user_id text not null,
    is_user boolean not null default false,
    role_label text not null default 'Fin',
    text text not null,
    created_at_millis bigint not null default 0,
    updated_at timestamptz not null default now()
);

create table if not exists public.pocketceo_customers (
    id text primary key,
    user_id text not null,
    name text not null,
    email text not null default '',
    phone text not null default '',
    loyalty_points bigint not null default 0,
    total_spent double precision not null default 0,
    notes text,
    updated_at timestamptz not null default now()
);

create table if not exists public.pocketceo_employees (
    id text primary key,
    user_id text not null,
    name text not null,
    role text not null,
    salary_monthly double precision not null default 0,
    shift text not null default '09:00 - 17:00',
    attendance_status text not null default 'PRESENT',
    performance_score bigint not null default 85,
    updated_at timestamptz not null default now()
);

alter table public.pocketceo_chat_messages enable row level security;
alter table public.pocketceo_customers enable row level security;
alter table public.pocketceo_employees enable row level security;

create policy "pocketceo_chat_messages_own" on public.pocketceo_chat_messages
    for all using (auth.uid()::text = user_id)
    with check (auth.uid()::text = user_id);

create policy "pocketceo_customers_own" on public.pocketceo_customers
    for all using (auth.uid()::text = user_id)
    with check (auth.uid()::text = user_id);

create policy "pocketceo_employees_own" on public.pocketceo_employees
    for all using (auth.uid()::text = user_id)
    with check (auth.uid()::text = user_id);
