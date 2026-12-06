-- =====================================================================
-- হিসাব খাতা (Hisab Khata) - Pesticide Shop Manager & Subscription System
-- Complete Idempotent Supabase PostgreSQL Schema, Functions, Triggers & RLS
-- Safe to run multiple times in Supabase Project -> SQL Editor.
-- =====================================================================

create extension if not exists "pgcrypto";

-- ---------------------------------------------------------------------
-- 1. CORE TABLES (SHOPS, PROFILES, ADMIN_USERS, SUBSCRIPTIONS, HISTORY)
-- ---------------------------------------------------------------------
create table if not exists public.shops (
  id uuid primary key default gen_random_uuid(),
  name text not null,
  owner_id uuid references auth.users(id) on delete set null,
  phone text,
  address text default '',
  account_status text not null default 'PENDING',
  subscription_plan text not null default 'ANNUAL_1000',
  subscription_fee numeric not null default 1000,
  subscription_start timestamptz,
  subscription_end timestamptz,
  allow_negative_stock boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

alter table public.shops drop constraint if exists shops_account_status_check;
alter table public.shops
  add constraint shops_account_status_check
  check (account_status in ('PENDING', 'ACTIVE', 'REJECTED', 'BLOCKED', 'EXPIRED'));

create table if not exists public.profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  full_name text not null,
  phone text not null default '',
  email text,
  role text not null default 'OWNER' check (role in ('OWNER', 'SALESMAN', 'ADMIN')),
  shop_id uuid references public.shops(id) on delete set null,
  account_status text not null default 'PENDING',
  subscription_status text not null default 'pending',
  rejection_reason text not null default '',
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

alter table public.profiles add column if not exists subscription_status text not null default 'pending';
alter table public.profiles add column if not exists rejection_reason text not null default '';
alter table public.profiles drop constraint if exists profiles_account_status_check;
alter table public.profiles
  add constraint profiles_account_status_check
  check (account_status in ('PENDING', 'ACTIVE', 'REJECTED', 'BLOCKED', 'EXPIRED'));
alter table public.profiles drop constraint if exists profiles_subscription_status_check;
alter table public.profiles
  add constraint profiles_subscription_status_check
  check (subscription_status in ('pending', 'active', 'rejected', 'expired', 'blocked'));

create table if not exists public.admin_users (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null unique references auth.users(id) on delete cascade,
  email text not null unique,
  full_name text not null default 'System Admin',
  role text not null default 'SUPER_ADMIN' check (role in ('SUPER_ADMIN', 'ADMIN')),
  is_active boolean not null default true,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.subscriptions (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null unique references auth.users(id) on delete cascade,
  shop_id uuid references public.shops(id) on delete set null,
  status text not null default 'pending' check (status in ('pending', 'active', 'rejected', 'expired', 'blocked')),
  plan_name text not null default 'ANNUAL_1000',
  amount numeric not null default 1000 check (amount >= 0),
  duration_days integer not null default 365 check (duration_days > 0),
  start_date timestamptz,
  expiry_date timestamptz,
  last_renewal_date timestamptz,
  notes text not null default '',
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists idx_subscriptions_user_id on public.subscriptions(user_id);
create index if not exists idx_subscriptions_status on public.subscriptions(status);
create index if not exists idx_subscriptions_expiry_date on public.subscriptions(expiry_date);
create index if not exists idx_subscriptions_created_at on public.subscriptions(created_at);

create table if not exists public.subscription_history (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  subscription_id uuid references public.subscriptions(id) on delete set null,
  action_type text not null check (action_type in ('activation', 'renewal', 'rejection', 'expiration', 'blocking', 'unblocking')),
  amount numeric not null default 0,
  duration_days integer not null default 0,
  start_date timestamptz,
  expiry_date timestamptz,
  created_at timestamptz not null default now(),
  admin_id uuid references auth.users(id) on delete set null,
  notes text not null default ''
);

create index if not exists idx_subscription_history_user_id on public.subscription_history(user_id);
create index if not exists idx_subscription_history_action_type on public.subscription_history(action_type);
create index if not exists idx_subscription_history_created_at on public.subscription_history(created_at desc);

-- ---------------------------------------------------------------------
-- 2. HELPER & SUBSCRIPTION CALCULATION SQL FUNCTIONS (SECURITY DEFINER)
-- ---------------------------------------------------------------------
create or replace function public.get_my_role()
returns text
language sql
stable
security definer
set search_path = public
as $$
  select role from public.profiles where id = auth.uid();
$$;

create or replace function public.get_my_shop_id()
returns uuid
language sql
stable
security definer
set search_path = public
as $$
  select shop_id from public.profiles where id = auth.uid();
$$;

create or replace function public.is_admin()
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select (
    exists (
      select 1 from public.admin_users au
      where au.user_id = auth.uid() and au.is_active = true
    )
    or coalesce((
      select (p.role = 'ADMIN' and p.account_status = 'ACTIVE')
      from public.profiles p
      where p.id = auth.uid()
    ), false)
  );
$$;

create or replace function public.remaining_subscription_days(p_expiry_date timestamptz)
returns integer
language sql
stable
as $$
  select case
    when p_expiry_date is null or p_expiry_date <= now() then 0
    else greatest(0, ceil(extract(epoch from (p_expiry_date - now())) / 86400.0)::integer)
  end;
$$;

create or replace function public.subscription_progress_percent(
  p_start_date timestamptz,
  p_expiry_date timestamptz
)
returns numeric
language sql
stable
as $$
  select case
    when p_start_date is null or p_expiry_date is null or p_expiry_date <= p_start_date or now() >= p_expiry_date then 0
    else round(
      least(
        100.0,
        greatest(
          0.0,
          (extract(epoch from (p_expiry_date - now())) / extract(epoch from (p_expiry_date - p_start_date))) * 100.0
        )
      ),
      1
    )
  end;
$$;

create or replace function public.is_shop_active(target_shop_id uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select exists (
    select 1
    from public.shops s
    left join public.subscriptions sub on sub.user_id = s.owner_id
    where s.id = target_shop_id
      and s.account_status = 'ACTIVE'
      and (sub.id is null or sub.status = 'active')
      and (s.subscription_end is null or s.subscription_end > now())
      and (sub.expiry_date is null or sub.expiry_date > now())
  );
$$;

-- Server-side automatic expiration function (enforced in DB, never trusting client clocks)
create or replace function public.expire_due_subscriptions(p_target_user_id uuid default null)
returns integer
language plpgsql
security definer
set search_path = public
as $$
declare
  v_row record;
  v_count integer := 0;
begin
  for v_row in
    select sub.id as sub_id, sub.user_id, sub.shop_id, sub.start_date, sub.expiry_date
    from public.subscriptions sub
    where sub.status = 'active'
      and sub.expiry_date is not null
      and now() >= sub.expiry_date
      and (p_target_user_id is null or sub.user_id = p_target_user_id)
    for update
  loop
    update public.subscriptions
    set status = 'expired',
        updated_at = now()
    where id = v_row.sub_id;

    update public.profiles
    set account_status = 'EXPIRED',
        subscription_status = 'expired',
        updated_at = now()
    where id = v_row.user_id;

    if v_row.shop_id is not null then
      update public.shops
      set account_status = 'EXPIRED',
          updated_at = now()
      where id = v_row.shop_id;
    end if;

    insert into public.subscription_history (
      user_id, subscription_id, action_type, amount, duration_days,
      start_date, expiry_date, admin_id, notes
    ) values (
      v_row.user_id, v_row.sub_id, 'expiration', 0, 0,
      v_row.start_date, v_row.expiry_date, null, 'Automatic expiration after 1-year period'
    );

    v_count := v_count + 1;
  end loop;

  return v_count;
end;
$$;

-- Helper to ensure a subscription row exists for any non-admin user
create or replace function public.ensure_user_subscription_row(p_user_id uuid)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
  v_sub_id uuid;
  v_shop_id uuid;
  v_status text;
  v_start timestamptz;
  v_end timestamptz;
begin
  select id into v_sub_id from public.subscriptions where user_id = p_user_id;
  if v_sub_id is not null then
    return v_sub_id;
  end if;

  select p.shop_id, lower(coalesce(s.account_status, p.account_status, 'PENDING')), s.subscription_start, s.subscription_end
  into v_shop_id, v_status, v_start, v_end
  from public.profiles p
  left join public.shops s on s.id = p.shop_id
  where p.id = p_user_id;

  if v_status not in ('pending', 'active', 'rejected', 'expired', 'blocked') then
    v_status := 'pending';
  end if;

  insert into public.subscriptions (
    user_id, shop_id, status, plan_name, amount, duration_days, start_date, expiry_date
  ) values (
    p_user_id, v_shop_id, v_status, 'ANNUAL_1000', 1000, 365, v_start, v_end
  )
  on conflict (user_id) do update set shop_id = coalesce(public.subscriptions.shop_id, excluded.shop_id)
  returning id into v_sub_id;

  return v_sub_id;
end;
$$;

-- User-facing RPC: returns caller's live subscription state after running server-side expiry check
create or replace function public.get_my_subscription_status()
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_uid uuid := auth.uid();
  v_profile record;
  v_shop record;
  v_sub record;
  v_effective_status text;
  v_days integer := 0;
  v_progress numeric := 0;
begin
  if v_uid is null then
    raise exception 'Authentication required';
  end if;

  perform public.expire_due_subscriptions(v_uid);

  select * into v_profile from public.profiles where id = v_uid;
  if not found then
    return jsonb_build_object('error', 'Profile not found');
  end if;

  if v_profile.role = 'ADMIN' then
    return jsonb_build_object(
      'user_id', v_profile.id,
      'role', 'ADMIN',
      'subscription_status', 'active',
      'account_status', v_profile.account_status,
      'is_admin', public.is_admin()
    );
  end if;

  if v_profile.shop_id is not null then
    select * into v_shop from public.shops where id = v_profile.shop_id;
  end if;

  -- Salesmen inherit their shop owner's subscription record
  if v_profile.role = 'SALESMAN' and v_shop.owner_id is not null then
    perform public.expire_due_subscriptions(v_shop.owner_id);
    perform public.ensure_user_subscription_row(v_shop.owner_id);
    select * into v_sub from public.subscriptions where user_id = v_shop.owner_id;
  else
    perform public.ensure_user_subscription_row(v_uid);
    select * into v_sub from public.subscriptions where user_id = v_uid;
  end if;

  v_effective_status := lower(coalesce(v_sub.status, v_profile.subscription_status, 'pending'));
  if v_effective_status = 'active' and v_sub.expiry_date is not null and now() >= v_sub.expiry_date then
    v_effective_status := 'expired';
  end if;
  if v_profile.role = 'SALESMAN' and upper(v_profile.account_status) = 'BLOCKED' then
    v_effective_status := 'blocked';
  end if;

  v_days := public.remaining_subscription_days(v_sub.expiry_date);
  v_progress := public.subscription_progress_percent(v_sub.start_date, v_sub.expiry_date);

  return jsonb_build_object(
    'user_id', v_profile.id,
    'full_name', v_profile.full_name,
    'phone', v_profile.phone,
    'email', v_profile.email,
    'role', v_profile.role,
    'shop_id', v_profile.shop_id,
    'shop_name', coalesce(v_shop.name, ''),
    'allow_negative_stock', coalesce(v_shop.allow_negative_stock, false),
    'subscription_status', v_effective_status,
    'account_status', upper(v_effective_status),
    'plan_name', coalesce(v_sub.plan_name, 'ANNUAL_1000'),
    'amount', coalesce(v_sub.amount, 1000),
    'duration_days', coalesce(v_sub.duration_days, 365),
    'start_date', v_sub.start_date,
    'expiry_date', v_sub.expiry_date,
    'last_renewal_date', v_sub.last_renewal_date,
    'remaining_days', v_days,
    'progress_percent', v_progress,
    'rejection_reason', coalesce(v_profile.rejection_reason, v_sub.notes, ''),
    'is_admin', false
  );
end;
$$;

-- Admin-only RPC: verify strict admin role from database
create or replace function public.admin_verify_access()
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_uid uuid := auth.uid();
  v_admin record;
begin
  if v_uid is null or not public.is_admin() then
    raise exception 'Unauthorized: Admin privileges required';
  end if;

  select * into v_admin from public.admin_users where user_id = v_uid and is_active = true;
  if found then
    return jsonb_build_object(
      'is_admin', true,
      'user_id', v_admin.user_id,
      'email', v_admin.email,
      'full_name', v_admin.full_name,
      'role', v_admin.role
    );
  end if;

  return jsonb_build_object(
    'is_admin', true,
    'user_id', v_uid,
    'email', coalesce((select email from public.profiles where id = v_uid), ''),
    'full_name', coalesce((select full_name from public.profiles where id = v_uid), 'System Admin'),
    'role', 'ADMIN'
  );
end;
$$;

-- Admin-only RPC: list all user/seller accounts with server-computed days & progress
create or replace function public.admin_get_accounts()
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_result jsonb;
begin
  if not public.is_admin() then
    raise exception 'Unauthorized: Admin privileges required';
  end if;

  perform public.expire_due_subscriptions(null);

  select coalesce(jsonb_agg(row_to_json(t) order by t.created_at desc), '[]'::jsonb)
  into v_result
  from (
    select
      p.id as user_id,
      p.full_name,
      p.email,
      p.phone,
      p.role,
      p.shop_id,
      coalesce(s.name, '') as shop_name,
      coalesce(s.address, '') as address,
      coalesce(sub.status, p.subscription_status, lower(p.account_status), 'pending') as subscription_status,
      upper(coalesce(sub.status, p.subscription_status, p.account_status, 'PENDING')) as account_status,
      coalesce(sub.plan_name, 'ANNUAL_1000') as plan_name,
      coalesce(sub.amount, 1000) as amount,
      coalesce(sub.duration_days, 365) as duration_days,
      coalesce(sub.start_date, s.subscription_start) as start_date,
      coalesce(sub.expiry_date, s.subscription_end) as expiry_date,
      sub.last_renewal_date,
      public.remaining_subscription_days(coalesce(sub.expiry_date, s.subscription_end)) as remaining_days,
      public.subscription_progress_percent(coalesce(sub.start_date, s.subscription_start), coalesce(sub.expiry_date, s.subscription_end)) as progress_percent,
      coalesce(nullif(p.rejection_reason, ''), sub.notes, '') as notes,
      p.created_at
    from public.profiles p
    left join public.shops s on s.id = p.shop_id
    left join public.subscriptions sub on sub.user_id = p.id
    where p.role = 'OWNER'
      and not exists (select 1 from public.admin_users au where au.user_id = p.id)
  ) t;

  return v_result;
end;
$$;

-- Admin-only RPC: Approve / Activate subscription (৳1,000 / 1 Year / 365 Days)
create or replace function public.admin_activate_subscription(
  p_user_id uuid,
  p_notes text default ''
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_admin_id uuid := auth.uid();
  v_shop_id uuid;
  v_sub_id uuid;
  v_now timestamptz := now();
  v_expiry timestamptz := v_now + interval '365 days';
begin
  if not public.is_admin() then
    raise exception 'Unauthorized: Admin privileges required';
  end if;

  select shop_id into v_shop_id from public.profiles where id = p_user_id;
  if not found then
    raise exception 'User profile not found';
  end if;

  v_sub_id := public.ensure_user_subscription_row(p_user_id);

  update public.subscriptions
  set status = 'active',
      plan_name = 'ANNUAL_1000',
      amount = 1000,
      duration_days = 365,
      start_date = v_now,
      expiry_date = v_expiry,
      last_renewal_date = v_now,
      notes = coalesce(p_notes, ''),
      updated_at = v_now
  where id = v_sub_id;

  update public.profiles
  set account_status = 'ACTIVE',
      subscription_status = 'active',
      rejection_reason = '',
      updated_at = v_now
  where id = p_user_id;

  if v_shop_id is not null then
    update public.shops
    set account_status = 'ACTIVE',
        subscription_plan = 'ANNUAL_1000',
        subscription_fee = 1000,
        subscription_start = v_now,
        subscription_end = v_expiry,
        updated_at = v_now
    where id = v_shop_id;
  end if;

  insert into public.subscription_history (
    user_id, subscription_id, action_type, amount, duration_days,
    start_date, expiry_date, admin_id, notes
  ) values (
    p_user_id, v_sub_id, 'activation', 1000, 365,
    v_now, v_expiry, v_admin_id, coalesce(nullif(p_notes, ''), 'Account approved & 1-year subscription activated')
  );

  return jsonb_build_object(
    'user_id', p_user_id,
    'status', 'active',
    'amount', 1000,
    'duration_days', 365,
    'start_date', v_now,
    'expiry_date', v_expiry
  );
end;
$$;

-- Admin-only RPC: Renew subscription for another 1 year (৳1,000 / 365 days)
create or replace function public.admin_renew_subscription(
  p_user_id uuid,
  p_notes text default ''
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_admin_id uuid := auth.uid();
  v_shop_id uuid;
  v_sub_id uuid;
  v_now timestamptz := now();
  v_expiry timestamptz := v_now + interval '365 days';
begin
  if not public.is_admin() then
    raise exception 'Unauthorized: Admin privileges required';
  end if;

  select shop_id into v_shop_id from public.profiles where id = p_user_id;
  if not found then
    raise exception 'User profile not found';
  end if;

  v_sub_id := public.ensure_user_subscription_row(p_user_id);

  update public.subscriptions
  set status = 'active',
      plan_name = 'ANNUAL_1000',
      amount = 1000,
      duration_days = 365,
      start_date = v_now,
      expiry_date = v_expiry,
      last_renewal_date = v_now,
      notes = coalesce(p_notes, ''),
      updated_at = v_now
  where id = v_sub_id;

  update public.profiles
  set account_status = 'ACTIVE',
      subscription_status = 'active',
      rejection_reason = '',
      updated_at = v_now
  where id = p_user_id;

  if v_shop_id is not null then
    update public.shops
    set account_status = 'ACTIVE',
        subscription_plan = 'ANNUAL_1000',
        subscription_fee = 1000,
        subscription_start = v_now,
        subscription_end = v_expiry,
        updated_at = v_now
    where id = v_shop_id;
  end if;

  insert into public.subscription_history (
    user_id, subscription_id, action_type, amount, duration_days,
    start_date, expiry_date, admin_id, notes
  ) values (
    p_user_id, v_sub_id, 'renewal', 1000, 365,
    v_now, v_expiry, v_admin_id, coalesce(nullif(p_notes, ''), 'Renewed for 1 year (৳1,000)')
  );

  return jsonb_build_object(
    'user_id', p_user_id,
    'status', 'active',
    'amount', 1000,
    'duration_days', 365,
    'start_date', v_now,
    'expiry_date', v_expiry
  );
end;
$$;

-- Admin-only RPC: Reject pending/user account
create or replace function public.admin_reject_account(
  p_user_id uuid,
  p_notes text default ''
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_admin_id uuid := auth.uid();
  v_shop_id uuid;
  v_sub_id uuid;
  v_reason text := coalesce(nullif(p_notes, ''), 'Application rejected by administrator');
begin
  if not public.is_admin() then
    raise exception 'Unauthorized: Admin privileges required';
  end if;

  select shop_id into v_shop_id from public.profiles where id = p_user_id;
  if not found then
    raise exception 'User profile not found';
  end if;

  v_sub_id := public.ensure_user_subscription_row(p_user_id);

  update public.subscriptions
  set status = 'rejected',
      notes = v_reason,
      updated_at = now()
  where id = v_sub_id;

  update public.profiles
  set account_status = 'REJECTED',
      subscription_status = 'rejected',
      rejection_reason = v_reason,
      updated_at = now()
  where id = p_user_id;

  if v_shop_id is not null then
    update public.shops
    set account_status = 'REJECTED',
        updated_at = now()
    where id = v_shop_id;
  end if;

  insert into public.subscription_history (
    user_id, subscription_id, action_type, amount, duration_days,
    start_date, expiry_date, admin_id, notes
  ) values (
    p_user_id, v_sub_id, 'rejection', 0, 0,
    null, null, v_admin_id, v_reason
  );

  return jsonb_build_object('user_id', p_user_id, 'status', 'rejected');
end;
$$;

-- Admin-only RPC: Block account
create or replace function public.admin_block_account(
  p_user_id uuid,
  p_notes text default ''
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_admin_id uuid := auth.uid();
  v_shop_id uuid;
  v_sub_id uuid;
  v_reason text := coalesce(nullif(p_notes, ''), 'Blocked by administrator');
begin
  if not public.is_admin() then
    raise exception 'Unauthorized: Admin privileges required';
  end if;

  select shop_id into v_shop_id from public.profiles where id = p_user_id;
  if not found then
    raise exception 'User profile not found';
  end if;

  v_sub_id := public.ensure_user_subscription_row(p_user_id);

  update public.subscriptions
  set status = 'blocked',
      notes = v_reason,
      updated_at = now()
  where id = v_sub_id;

  update public.profiles
  set account_status = 'BLOCKED',
      subscription_status = 'blocked',
      updated_at = now()
  where id = p_user_id;

  if v_shop_id is not null then
    update public.shops
    set account_status = 'BLOCKED',
        updated_at = now()
    where id = v_shop_id;
  end if;

  insert into public.subscription_history (
    user_id, subscription_id, action_type, amount, duration_days,
    start_date, expiry_date, admin_id, notes
  ) values (
    p_user_id, v_sub_id, 'blocking', 0, 0,
    null, null, v_admin_id, v_reason
  );

  return jsonb_build_object('user_id', p_user_id, 'status', 'blocked');
end;
$$;

-- Admin-only RPC: Unblock account (restores active if unexpired, expired if past expiry, else pending)
create or replace function public.admin_unblock_account(
  p_user_id uuid,
  p_notes text default ''
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_admin_id uuid := auth.uid();
  v_shop_id uuid;
  v_sub_id uuid;
  v_sub record;
  v_restored_status text;
  v_upper_status text;
begin
  if not public.is_admin() then
    raise exception 'Unauthorized: Admin privileges required';
  end if;

  select shop_id into v_shop_id from public.profiles where id = p_user_id;
  if not found then
    raise exception 'User profile not found';
  end if;

  v_sub_id := public.ensure_user_subscription_row(p_user_id);
  select * into v_sub from public.subscriptions where id = v_sub_id;

  if v_sub.expiry_date is not null and v_sub.expiry_date > now() then
    v_restored_status := 'active';
  elsif v_sub.expiry_date is not null and v_sub.expiry_date <= now() then
    v_restored_status := 'expired';
  else
    v_restored_status := 'pending';
  end if;

  v_upper_status := upper(v_restored_status);

  update public.subscriptions
  set status = v_restored_status,
      updated_at = now()
  where id = v_sub_id;

  update public.profiles
  set account_status = v_upper_status,
      subscription_status = v_restored_status,
      updated_at = now()
  where id = p_user_id;

  if v_shop_id is not null then
    update public.shops
    set account_status = v_upper_status,
        updated_at = now()
    where id = v_shop_id;
  end if;

  insert into public.subscription_history (
    user_id, subscription_id, action_type, amount, duration_days,
    start_date, expiry_date, admin_id, notes
  ) values (
    p_user_id, v_sub_id, 'unblocking', 0, 0,
    v_sub.start_date, v_sub.expiry_date, v_admin_id, coalesce(nullif(p_notes, ''), 'Account unblocked by administrator')
  );

  return jsonb_build_object('user_id', p_user_id, 'status', v_restored_status);
end;
$$;

-- Admin-only RPC: Mark account expired immediately on server
create or replace function public.admin_expire_account(
  p_user_id uuid,
  p_notes text default ''
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_admin_id uuid := auth.uid();
  v_shop_id uuid;
  v_sub_id uuid;
  v_now timestamptz := now();
begin
  if not public.is_admin() then
    raise exception 'Unauthorized: Admin privileges required';
  end if;

  select shop_id into v_shop_id from public.profiles where id = p_user_id;
  if not found then
    raise exception 'User profile not found';
  end if;

  v_sub_id := public.ensure_user_subscription_row(p_user_id);

  update public.subscriptions
  set status = 'expired',
      expiry_date = v_now,
      updated_at = v_now
  where id = v_sub_id;

  update public.profiles
  set account_status = 'EXPIRED',
      subscription_status = 'expired',
      updated_at = v_now
  where id = p_user_id;

  if v_shop_id is not null then
    update public.shops
    set account_status = 'EXPIRED',
        subscription_end = v_now,
        updated_at = v_now
    where id = v_shop_id;
  end if;

  insert into public.subscription_history (
    user_id, subscription_id, action_type, amount, duration_days,
    start_date, expiry_date, admin_id, notes
  ) values (
    p_user_id, v_sub_id, 'expiration', 0, 0,
    null, v_now, v_admin_id, coalesce(nullif(p_notes, ''), 'Marked expired by administrator')
  );

  return jsonb_build_object('user_id', p_user_id, 'status', 'expired');
end;
$$;

-- BEFORE INSERT trigger: auto-confirm email so registration works immediately without OTP
create or replace function public.auto_confirm_auth_user()
returns trigger
language plpgsql
security definer
set search_path = auth, public
as $$
begin
  if new.email_confirmed_at is null then
    new.email_confirmed_at := now();
  end if;
  return new;
end;
$$;

drop trigger if exists on_auth_user_auto_confirm on auth.users;
create trigger on_auth_user_auto_confirm
  before insert on auth.users
  for each row execute function public.auto_confirm_auth_user();

-- AFTER INSERT trigger: handles Owner, Salesman, Admin profiles + initial pending subscription
create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
declare
  v_role text;
  v_full_name text;
  v_phone text;
  v_shop_name text;
  v_shop_id uuid;
  v_invited_by uuid;
begin
  v_role := coalesce(new.raw_user_meta_data->>'role', 'OWNER');
  v_full_name := coalesce(nullif(new.raw_user_meta_data->>'full_name', ''), 'Seller');
  v_phone := coalesce(nullif(new.raw_user_meta_data->>'phone', ''), new.email);
  v_shop_name := coalesce(nullif(new.raw_user_meta_data->>'shop_name', ''), v_full_name || ' Agro');

  if v_role = 'ADMIN' then
    perform pg_advisory_xact_lock(88421001);
    if exists (select 1 from public.admin_users where is_active = true)
       or exists (select 1 from public.profiles where role = 'ADMIN' and account_status = 'ACTIVE') then
      raise exception 'Administrator account already exists. Please use Admin Login.';
    end if;

    insert into public.profiles (id, full_name, phone, email, role, shop_id, account_status, subscription_status)
    values (new.id, coalesce(nullif(new.raw_user_meta_data->>'full_name', ''), 'Administrator'), v_phone, new.email, 'ADMIN', null, 'ACTIVE', 'active')
    on conflict (id) do update
      set role = 'ADMIN', shop_id = null, account_status = 'ACTIVE', subscription_status = 'active', email = new.email;

    insert into public.admin_users (user_id, email, full_name, role, is_active)
    values (new.id, lower(new.email), coalesce(nullif(new.raw_user_meta_data->>'full_name', ''), 'Administrator'), 'SUPER_ADMIN', true)
    on conflict (user_id) do update
      set email = lower(new.email), is_active = true;
    return new;
  end if;

  if v_role = 'SALESMAN' and (new.raw_user_meta_data->>'shop_id') is not null then
    v_shop_id := (new.raw_user_meta_data->>'shop_id')::uuid;
    v_invited_by := nullif(new.raw_user_meta_data->>'invited_by', '')::uuid;

    if exists (
      select 1 from public.profiles p
      where p.id = v_invited_by and p.role = 'OWNER' and p.shop_id = v_shop_id
    ) then
      insert into public.profiles (id, full_name, phone, email, role, shop_id, account_status, subscription_status)
      values (new.id, v_full_name, v_phone, new.email, 'SALESMAN', v_shop_id, 'ACTIVE', 'active')
      on conflict (id) do nothing;
      return new;
    end if;
  end if;

  -- Default: New Seller/Owner starts with subscription_status = 'pending' until Admin approves
  insert into public.shops (name, owner_id, phone, account_status, subscription_plan, subscription_fee)
  values (v_shop_name, new.id, v_phone, 'PENDING', 'ANNUAL_1000', 1000)
  returning id into v_shop_id;

  insert into public.profiles (id, full_name, phone, email, role, shop_id, account_status, subscription_status)
  values (new.id, v_full_name, v_phone, new.email, 'OWNER', v_shop_id, 'PENDING', 'pending')
  on conflict (id) do nothing;

  insert into public.subscriptions (
    user_id, shop_id, status, plan_name, amount, duration_days, start_date, expiry_date
  ) values (
    new.id, v_shop_id, 'pending', 'ANNUAL_1000', 1000, 365, null, null
  )
  on conflict (user_id) do nothing;

  return new;
end;
$$;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
  after insert on auth.users
  for each row execute function public.handle_new_user();

-- ---------------------------------------------------------------------
-- 3. MASTER DATABASE & SHOP BUSINESS TABLES (PRESERVED)
-- ---------------------------------------------------------------------
create table if not exists public.master_companies (
  id uuid primary key default gen_random_uuid(),
  name text not null unique,
  is_active boolean not null default true,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.master_brands (
  id uuid primary key default gen_random_uuid(),
  company_id uuid references public.master_companies(id) on delete set null,
  company_name text not null default '',
  name text not null,
  is_active boolean not null default true,
  created_at timestamptz not null default now()
);

create table if not exists public.master_categories (
  id uuid primary key default gen_random_uuid(),
  name text not null unique,
  name_bn text not null default '',
  is_active boolean not null default true,
  created_at timestamptz not null default now()
);

create table if not exists public.master_products (
  id uuid primary key default gen_random_uuid(),
  company_id uuid references public.master_companies(id) on delete set null,
  company_name text not null,
  brand text not null default '',
  product_name text not null,
  category text not null default '',
  active_ingredient text not null default '',
  package_size text not null default '',
  unit text not null default 'pcs',
  barcode text not null default '',
  qr_code text not null default '',
  product_code text not null default '',
  is_active boolean not null default true,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.shop_products (
  id uuid primary key default gen_random_uuid(),
  shop_id uuid not null references public.shops(id) on delete cascade,
  master_product_id uuid references public.master_products(id) on delete set null,
  company_name text not null,
  brand text not null default '',
  product_name text not null,
  category text not null default '',
  active_ingredient text not null default '',
  package_size text not null default '',
  unit text not null default 'pcs',
  barcode text not null default '',
  qr_code text not null default '',
  product_code text not null default '',
  registration_number text not null default '',
  formulation text not null default '',
  strength text not null default '',
  crop_use text not null default '',
  is_officially_verified boolean not null default false,
  purchase_price numeric not null default 0,
  selling_price numeric not null default 0,
  quantity numeric not null default 0,
  min_stock numeric not null default 5,
  supplier text not null default '',
  date_received text not null default '',
  is_active boolean not null default true,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

alter table public.shop_products add column if not exists registration_number text not null default '';
alter table public.shop_products add column if not exists formulation text not null default '';
alter table public.shop_products add column if not exists strength text not null default '';
alter table public.shop_products add column if not exists crop_use text not null default '';
alter table public.shop_products add column if not exists recommended_crops text not null default '';
alter table public.shop_products add column if not exists recommended_pests text not null default '';
alter table public.shop_products add column if not exists dosage text not null default '';
alter table public.shop_products add column if not exists description text not null default '';
alter table public.shop_products add column if not exists is_officially_verified boolean not null default false;
alter table public.shop_products add column if not exists photo_url text not null default '';
alter table public.shop_products add column if not exists photo_signature text not null default '';

-- Product Photos Storage Bucket (idempotent)
do $$
begin
  insert into storage.buckets (id, name, public)
  values ('product-photos', 'product-photos', true)
  on conflict (id) do nothing;
exception when others then null;
end;
$$;

do $$
begin
  drop policy if exists "product_photos_public_read" on storage.objects;
  create policy "product_photos_public_read" on storage.objects
    for select using (bucket_id = 'product-photos');

  drop policy if exists "product_photos_shop_write" on storage.objects;
  create policy "product_photos_shop_write" on storage.objects
    for insert with check (
      bucket_id = 'product-photos'
      and auth.uid() is not null
      and (storage.foldername(name))[1] = public.get_my_shop_id()::text
    );

  drop policy if exists "product_photos_shop_update" on storage.objects;
  create policy "product_photos_shop_update" on storage.objects
    for update using (
      bucket_id = 'product-photos'
      and auth.uid() is not null
      and (storage.foldername(name))[1] = public.get_my_shop_id()::text
    );

  drop policy if exists "product_photos_shop_delete" on storage.objects;
  create policy "product_photos_shop_delete" on storage.objects
    for delete using (
      bucket_id = 'product-photos'
      and auth.uid() is not null
      and (storage.foldername(name))[1] = public.get_my_shop_id()::text
    );
exception when others then null;
end;
$$;

-- Official Bangladesh DAE Registered Pesticide Registry Cache
create table if not exists public.dae_pesticide_companies (
  id text primary key,
  name text not null,
  name_bn text not null default '',
  source_url text not null default 'https://prism.dae.gov.bd/pesticide-list',
  registered_product_count integer not null default 0,
  is_officially_verified boolean not null default true,
  last_synced_at timestamptz not null default now()
);

create index if not exists idx_dae_companies_name on public.dae_pesticide_companies (name);
alter table public.dae_pesticide_companies add column if not exists normalized_name text not null default '';
alter table public.dae_pesticide_companies add column if not exists source text not null default 'dae';
alter table public.dae_pesticide_companies add column if not exists created_at timestamptz not null default now();
create index if not exists idx_dae_companies_normalized_name on public.dae_pesticide_companies (normalized_name);

create table if not exists public.dae_pesticide_products (
  id text primary key,
  company_id text not null references public.dae_pesticide_companies(id) on delete cascade,
  company_name text not null,
  brand_name text not null,
  registration_number text not null default '',
  generic_name text not null default '',
  formulation text not null default '',
  strength text not null default '',
  pesticide_category text not null default '',
  crop_use text not null default '',
  pack_size text not null default '',
  unit text not null default 'pcs',
  source_url text not null default 'https://prism.dae.gov.bd/pesticide-list',
  is_officially_verified boolean not null default true,
  last_synced_at timestamptz not null default now()
);

create index if not exists idx_dae_products_company_id on public.dae_pesticide_products (company_id);
create index if not exists idx_dae_products_company_name on public.dae_pesticide_products (company_name);
create index if not exists idx_dae_products_reg_no on public.dae_pesticide_products (registration_number);
create index if not exists idx_dae_products_brand_name on public.dae_pesticide_products (brand_name);
create index if not exists idx_dae_products_generic_name on public.dae_pesticide_products (generic_name);
alter table public.dae_pesticide_products add column if not exists brand_name_bn text not null default '';
alter table public.dae_pesticide_products add column if not exists normalized_product_name text not null default '';
alter table public.dae_pesticide_products add column if not exists recommended_crops text not null default '';
alter table public.dae_pesticide_products add column if not exists recommended_pests text not null default '';
alter table public.dae_pesticide_products add column if not exists dosage text not null default '';
alter table public.dae_pesticide_products add column if not exists source text not null default 'dae';
alter table public.dae_pesticide_products add column if not exists created_at timestamptz not null default now();
create index if not exists idx_dae_products_normalized_name on public.dae_pesticide_products (normalized_product_name);

create table if not exists public.customers (
  id uuid primary key default gen_random_uuid(),
  shop_id uuid not null references public.shops(id) on delete cascade,
  name text not null,
  phone text not null default '',
  address text not null default '',
  notes text not null default '',
  total_purchase numeric not null default 0,
  total_paid numeric not null default 0,
  total_due numeric not null default 0,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.sales (
  id uuid primary key default gen_random_uuid(),
  shop_id uuid not null references public.shops(id) on delete cascade,
  seller_id uuid not null,
  seller_name text not null default '',
  customer_id uuid references public.customers(id) on delete set null,
  customer_name text not null default '',
  product_id uuid not null references public.shop_products(id) on delete restrict,
  company_name text not null,
  product_name text not null,
  package_size text not null default '',
  unit text not null default 'pcs',
  quantity numeric not null,
  default_selling_price numeric not null,
  actual_sale_price numeric not null,
  purchase_price numeric not null,
  total_amount numeric not null,
  paid_amount numeric not null,
  due_amount numeric not null,
  profit_amount numeric not null,
  payment_type text not null check (payment_type in ('CASH', 'DUE', 'PARTIAL')),
  sale_date text not null,
  sale_time text not null,
  reference_number text not null default '',
  notes text not null default '',
  created_at timestamptz not null default now()
);

alter table public.sales add column if not exists reference_number text not null default '';
alter table public.sales add column if not exists customer_phone text not null default '';
alter table public.sales add column if not exists item_count integer not null default 1;

create table if not exists public.sale_items (
  id uuid primary key default gen_random_uuid(),
  sale_id uuid not null references public.sales(id) on delete cascade,
  shop_id uuid not null references public.shops(id) on delete cascade,
  product_id uuid not null references public.shop_products(id) on delete restrict,
  company_name text not null default '',
  product_name text not null,
  package_size text not null default '',
  unit text not null default 'pcs',
  quantity numeric not null,
  default_selling_price numeric not null,
  actual_sale_price numeric not null,
  purchase_price numeric not null,
  subtotal numeric not null,
  profit_amount numeric not null,
  photo_url text not null default '',
  created_at timestamptz not null default now()
);

create index if not exists idx_sale_items_sale_id on public.sale_items (sale_id);
create index if not exists idx_sale_items_shop_id on public.sale_items (shop_id);

create table if not exists public.customer_payments (
  id uuid primary key default gen_random_uuid(),
  shop_id uuid not null references public.shops(id) on delete cascade,
  customer_id uuid not null references public.customers(id) on delete cascade,
  amount numeric not null,
  payment_date text not null,
  payment_time text not null,
  note text not null default '',
  recorded_by uuid,
  recorded_by_name text not null default '',
  created_at timestamptz not null default now()
);

create table if not exists public.stock_movements (
  id uuid primary key default gen_random_uuid(),
  shop_id uuid not null references public.shops(id) on delete cascade,
  product_id uuid not null references public.shop_products(id) on delete cascade,
  product_name text not null,
  company_name text not null,
  movement_type text not null check (movement_type in ('STOCK_RECEIVED', 'SALE', 'ADJUSTMENT', 'RETURN', 'OTHER')),
  quantity_change numeric not null,
  previous_stock numeric not null,
  new_stock numeric not null,
  unit_purchase_price numeric not null default 0,
  unit_selling_price numeric not null default 0,
  total_value numeric not null default 0,
  supplier text not null default '',
  movement_date text not null,
  movement_time text not null,
  user_id uuid,
  user_name text not null default '',
  client_request_id text not null default '',
  note text not null default '',
  created_at timestamptz not null default now()
);

alter table public.stock_movements add column if not exists client_request_id text not null default '';

create table if not exists public.expenses (
  id uuid primary key default gen_random_uuid(),
  shop_id uuid not null references public.shops(id) on delete cascade,
  name text not null,
  amount numeric not null,
  category text not null default '',
  expense_date text not null,
  note text not null default '',
  recorded_by uuid,
  created_at timestamptz not null default now()
);

-- ---------------------------------------------------------------------
-- 4. ROW LEVEL SECURITY (RLS) - ZERO-TRUST IDEMPOTENT POLICIES
-- ---------------------------------------------------------------------
alter table public.shops enable row level security;
alter table public.profiles enable row level security;
alter table public.admin_users enable row level security;
alter table public.subscriptions enable row level security;
alter table public.subscription_history enable row level security;
alter table public.master_companies enable row level security;
alter table public.master_brands enable row level security;
alter table public.master_categories enable row level security;
alter table public.master_products enable row level security;
alter table public.shop_products enable row level security;
alter table public.customers enable row level security;
alter table public.sales enable row level security;
alter table public.sale_items enable row level security;
alter table public.customer_payments enable row level security;
alter table public.stock_movements enable row level security;
alter table public.expenses enable row level security;
alter table public.dae_pesticide_companies enable row level security;
alter table public.dae_pesticide_products enable row level security;

-- ADMIN_USERS policies (strictly read-only for own record or active admin; no self-promotion)
drop policy if exists "admin_users_select_own_or_admin" on public.admin_users;
create policy "admin_users_select_own_or_admin" on public.admin_users
  for select using (user_id = auth.uid() or public.is_admin());

-- SUBSCRIPTIONS policies (users can ONLY read own; admins read all; mutations via SECURITY DEFINER RPC)
drop policy if exists "subscriptions_select_own_or_admin" on public.subscriptions;
create policy "subscriptions_select_own_or_admin" on public.subscriptions
  for select using (user_id = auth.uid() or public.is_admin());

drop policy if exists "subscriptions_admin_write" on public.subscriptions;
create policy "subscriptions_admin_write" on public.subscriptions
  for all using (public.is_admin()) with check (public.is_admin());

-- SUBSCRIPTION_HISTORY policies (users can ONLY read own; admins read all; immutable from client)
drop policy if exists "subscription_history_select_own_or_admin" on public.subscription_history;
create policy "subscription_history_select_own_or_admin" on public.subscription_history
  for select using (user_id = auth.uid() or public.is_admin());

-- SHOPS policies
drop policy if exists "shops_select_own_or_admin" on public.shops;
create policy "shops_select_own_or_admin" on public.shops
  for select using (id = public.get_my_shop_id() or public.is_admin());

drop policy if exists "shops_update_owner_or_admin" on public.shops;
create policy "shops_update_owner_or_admin" on public.shops
  for update using (
    (id = public.get_my_shop_id() and public.get_my_role() = 'OWNER')
    or public.is_admin()
  )
  with check (
    (
      id = public.get_my_shop_id()
      and public.get_my_role() = 'OWNER'
      and owner_id is not distinct from (select s.owner_id from public.shops s where s.id = shops.id)
      and account_status = (select s.account_status from public.shops s where s.id = shops.id)
      and subscription_plan = (select s.subscription_plan from public.shops s where s.id = shops.id)
      and subscription_fee = (select s.subscription_fee from public.shops s where s.id = shops.id)
      and subscription_start is not distinct from (select s.subscription_start from public.shops s where s.id = shops.id)
      and subscription_end is not distinct from (select s.subscription_end from public.shops s where s.id = shops.id)
    )
    or public.is_admin()
  );

-- PROFILES policies (owners cannot self-elevate role, shop_id, or subscription_status/account_status)
drop policy if exists "profiles_select_shop_or_admin" on public.profiles;
create policy "profiles_select_shop_or_admin" on public.profiles
  for select using (
    id = auth.uid()
    or shop_id = public.get_my_shop_id()
    or public.is_admin()
  );

drop policy if exists "profiles_update_owner_or_admin" on public.profiles;
create policy "profiles_update_owner_or_admin" on public.profiles
  for update using (
    id = auth.uid()
    or (shop_id = public.get_my_shop_id() and public.get_my_role() = 'OWNER')
    or public.is_admin()
  )
  with check (
    public.is_admin()
    or (
      role = (select p.role from public.profiles p where p.id = profiles.id)
      and shop_id is not distinct from (select p.shop_id from public.profiles p where p.id = profiles.id)
      and account_status = (select p.account_status from public.profiles p where p.id = profiles.id)
      and subscription_status = (select p.subscription_status from public.profiles p where p.id = profiles.id)
    )
  );

-- MASTER DATA policies
drop policy if exists "master_companies_read" on public.master_companies;
create policy "master_companies_read" on public.master_companies
  for select using (auth.uid() is not null);
drop policy if exists "master_companies_admin_write" on public.master_companies;
create policy "master_companies_admin_write" on public.master_companies
  for all using (public.is_admin()) with check (public.is_admin());

drop policy if exists "master_brands_read" on public.master_brands;
create policy "master_brands_read" on public.master_brands
  for select using (auth.uid() is not null);
drop policy if exists "master_brands_admin_write" on public.master_brands;
create policy "master_brands_admin_write" on public.master_brands
  for all using (public.is_admin()) with check (public.is_admin());

drop policy if exists "master_categories_read" on public.master_categories;
create policy "master_categories_read" on public.master_categories
  for select using (auth.uid() is not null);
drop policy if exists "master_categories_admin_write" on public.master_categories;
create policy "master_categories_admin_write" on public.master_categories
  for all using (public.is_admin()) with check (public.is_admin());

drop policy if exists "master_products_read" on public.master_products;
create policy "master_products_read" on public.master_products
  for select using (auth.uid() is not null);
drop policy if exists "master_products_admin_write" on public.master_products;
create policy "master_products_admin_write" on public.master_products
  for all using (public.is_admin()) with check (public.is_admin());

-- DAE OFFICIAL PESTICIDE REGISTRY policies (readable by authenticated users; official portal sync or admin can upsert)
drop policy if exists "dae_pesticide_companies_read" on public.dae_pesticide_companies;
create policy "dae_pesticide_companies_read" on public.dae_pesticide_companies
  for select using (auth.uid() is not null);
drop policy if exists "dae_pesticide_companies_write" on public.dae_pesticide_companies;
create policy "dae_pesticide_companies_write" on public.dae_pesticide_companies
  for all using (public.is_admin() or (auth.uid() is not null and is_officially_verified = true))
  with check (public.is_admin() or (auth.uid() is not null and is_officially_verified = true));

drop policy if exists "dae_pesticide_products_read" on public.dae_pesticide_products;
create policy "dae_pesticide_products_read" on public.dae_pesticide_products
  for select using (auth.uid() is not null);
drop policy if exists "dae_pesticide_products_write" on public.dae_pesticide_products;
create policy "dae_pesticide_products_write" on public.dae_pesticide_products
  for all using (public.is_admin() or (auth.uid() is not null and is_officially_verified = true))
  with check (public.is_admin() or (auth.uid() is not null and is_officially_verified = true));

-- SHOP BUSINESS TABLES policies
drop policy if exists "shop_products_select" on public.shop_products;
create policy "shop_products_select" on public.shop_products
  for select using (shop_id = public.get_my_shop_id() or public.is_admin());
drop policy if exists "shop_products_write" on public.shop_products;
create policy "shop_products_write" on public.shop_products
  for all using (shop_id = public.get_my_shop_id() and public.is_shop_active(shop_id))
  with check (shop_id = public.get_my_shop_id() and public.is_shop_active(shop_id));

drop policy if exists "customers_select" on public.customers;
create policy "customers_select" on public.customers
  for select using (shop_id = public.get_my_shop_id() or public.is_admin());
drop policy if exists "customers_write" on public.customers;
create policy "customers_write" on public.customers
  for all using (shop_id = public.get_my_shop_id() and public.is_shop_active(shop_id))
  with check (shop_id = public.get_my_shop_id() and public.is_shop_active(shop_id));

drop policy if exists "sales_select" on public.sales;
create policy "sales_select" on public.sales
  for select using (shop_id = public.get_my_shop_id() or public.is_admin());
drop policy if exists "sales_write" on public.sales;
create policy "sales_write" on public.sales
  for all using (shop_id = public.get_my_shop_id() and public.is_shop_active(shop_id))
  with check (shop_id = public.get_my_shop_id() and public.is_shop_active(shop_id));

drop policy if exists "sale_items_select" on public.sale_items;
create policy "sale_items_select" on public.sale_items
  for select using (shop_id = public.get_my_shop_id() or public.is_admin());
drop policy if exists "sale_items_write" on public.sale_items;
create policy "sale_items_write" on public.sale_items
  for all using (shop_id = public.get_my_shop_id() and public.is_shop_active(shop_id))
  with check (shop_id = public.get_my_shop_id() and public.is_shop_active(shop_id));

drop policy if exists "customer_payments_select" on public.customer_payments;
create policy "customer_payments_select" on public.customer_payments
  for select using (shop_id = public.get_my_shop_id() or public.is_admin());
drop policy if exists "customer_payments_write" on public.customer_payments;
create policy "customer_payments_write" on public.customer_payments
  for all using (shop_id = public.get_my_shop_id() and public.is_shop_active(shop_id))
  with check (shop_id = public.get_my_shop_id() and public.is_shop_active(shop_id));

drop policy if exists "stock_movements_select" on public.stock_movements;
create policy "stock_movements_select" on public.stock_movements
  for select using (shop_id = public.get_my_shop_id() or public.is_admin());
drop policy if exists "stock_movements_write" on public.stock_movements;
create policy "stock_movements_write" on public.stock_movements
  for all using (shop_id = public.get_my_shop_id() and public.is_shop_active(shop_id))
  with check (shop_id = public.get_my_shop_id() and public.is_shop_active(shop_id));

drop policy if exists "expenses_select" on public.expenses;
create policy "expenses_select" on public.expenses
  for select using (shop_id = public.get_my_shop_id() or public.is_admin());
drop policy if exists "expenses_owner_write" on public.expenses;
create policy "expenses_owner_write" on public.expenses
  for all using (
    shop_id = public.get_my_shop_id()
    and public.get_my_role() = 'OWNER'
    and public.is_shop_active(shop_id)
  )
  with check (
    shop_id = public.get_my_shop_id()
    and public.get_my_role() = 'OWNER'
    and public.is_shop_active(shop_id)
  );

-- ---------------------------------------------------------------------
-- 5. AUTO-CONFIRM, BACKFILL SUBSCRIPTIONS, REALTIME, PG_CRON & ADMIN SEED
-- ---------------------------------------------------------------------
update auth.users
set email_confirmed_at = coalesce(email_confirmed_at, now())
where email_confirmed_at is null;

-- Backfill subscriptions for existing non-admin owners
do $$
declare
  v_owner record;
begin
  for v_owner in
    select p.id from public.profiles p where p.role = 'OWNER'
  loop
    perform public.ensure_user_subscription_row(v_owner.id);
  end loop;
end;
$$;

-- Enable Supabase Realtime publication for live subscription/account changes
do $$
begin
  if exists (select 1 from pg_publication where pubname = 'supabase_realtime') then
    begin alter publication supabase_realtime add table public.subscriptions; exception when duplicate_object then null; end;
    begin alter publication supabase_realtime add table public.profiles; exception when duplicate_object then null; end;
    begin alter publication supabase_realtime add table public.shops; exception when duplicate_object then null; end;
    begin alter publication supabase_realtime add table public.subscription_history; exception when duplicate_object then null; end;
  end if;
exception when others then null;
end;
$$;

-- Schedule automatic server-side expiration job via pg_cron when available
do $$
begin
  if exists (select 1 from pg_extension where extname = 'pg_cron') then
    perform cron.unschedule('hisabkhata_expire_subscriptions')
    where exists (select 1 from cron.job where jobname = 'hisabkhata_expire_subscriptions');
    perform cron.schedule(
      'hisabkhata_expire_subscriptions',
      '*/15 * * * *',
      $cron$select public.expire_due_subscriptions(null);$cron$
    );
  end if;
exception when others then null;
end;
$$;

-- First-time Admin Setup RPCs (no hard-coded credentials; one-time atomic claim when 0 admins exist)
create or replace function public.admin_exists()
returns jsonb
language sql
stable
security definer
set search_path = public
as $$
  select jsonb_build_object(
    'exists',
    exists (select 1 from public.admin_users where is_active = true)
    or exists (select 1 from public.profiles where role = 'ADMIN' and account_status = 'ACTIVE')
  );
$$;

grant execute on function public.admin_exists() to anon, authenticated;

create or replace function public.claim_initial_admin(p_full_name text default 'Administrator')
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_uid uuid := auth.uid();
  v_email text;
  v_name text := coalesce(nullif(trim(p_full_name), ''), 'Administrator');
begin
  if v_uid is null then
    raise exception 'Authentication required';
  end if;

  perform pg_advisory_xact_lock(88421001);

  if exists (select 1 from public.admin_users where is_active = true and user_id <> v_uid)
     or exists (select 1 from public.profiles where role = 'ADMIN' and account_status = 'ACTIVE' and id <> v_uid) then
    raise exception 'Administrator account already exists';
  end if;

  select email into v_email from auth.users where id = v_uid;
  if v_email is null then
    raise exception 'User record not found';
  end if;

  delete from public.subscriptions where user_id = v_uid;

  insert into public.profiles (id, full_name, phone, email, role, shop_id, account_status, subscription_status)
  values (v_uid, v_name, '', lower(v_email), 'ADMIN', null, 'ACTIVE', 'active')
  on conflict (id) do update
    set role = 'ADMIN',
        shop_id = null,
        account_status = 'ACTIVE',
        subscription_status = 'active',
        email = lower(v_email),
        full_name = v_name;

  insert into public.admin_users (user_id, email, full_name, role, is_active)
  values (v_uid, lower(v_email), v_name, 'SUPER_ADMIN', true)
  on conflict (user_id) do update
    set email = lower(v_email),
        full_name = v_name,
        is_active = true,
        role = 'SUPER_ADMIN';

  return jsonb_build_object(
    'is_admin', true,
    'user_id', v_uid,
    'email', lower(v_email),
    'full_name', v_name,
    'role', 'SUPER_ADMIN'
  );
end;
$$;

grant execute on function public.claim_initial_admin(text) to authenticated;
grant execute on function public.get_my_subscription_status() to authenticated;
grant execute on function public.admin_verify_access() to authenticated;
grant execute on function public.admin_get_accounts() to authenticated;
grant execute on function public.admin_activate_subscription(uuid, text) to authenticated;
grant execute on function public.admin_renew_subscription(uuid, text) to authenticated;
grant execute on function public.admin_reject_account(uuid, text) to authenticated;
grant execute on function public.admin_block_account(uuid, text) to authenticated;
grant execute on function public.admin_unblock_account(uuid, text) to authenticated;
grant execute on function public.admin_expire_account(uuid, text) to authenticated;
