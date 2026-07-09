-- Enable UUID-OSSP extension for generating random UUIDs
create extension if not exists "uuid-ossp";

-- =========================================================================
-- 1. USERS (Profiles) Table
-- Links 1-to-1 with Supabase auth.users to store application-specific data.
-- =========================================================================
create table public.users (
    id uuid primary key references auth.users(id) on delete cascade,
    full_name text not null,
    email text not null unique,
    mobile_number text,
    profile_image text,
    created_at timestamptz default now() not null,
    updated_at timestamptz default now() not null,
    is_deleted boolean default false not null
);

-- =========================================================================
-- 2. BATCHES Table
-- Created by users. Organized by batch schedule.
-- Uses composite key (batch_id, created_by) to support local Room auto-increment.
-- =========================================================================
create table public.batches (
    batch_id bigint not null,
    created_by uuid references public.users(id) on delete cascade not null,
    name text not null,
    time text not null,
    total_students integer default 0 not null,
    created_at timestamptz default now() not null,
    updated_at timestamptz default now() not null,
    is_deleted boolean default false not null,
    primary key (batch_id, created_by)
);

-- =========================================================================
-- 3. STUDENTS Table
-- Registered students associated with a batch.
-- Uses composite key (id, created_by) to support local Room auto-increment.
-- =========================================================================
create table public.students (
    id bigint not null,
    created_by uuid references public.users(id) on delete cascade not null,
    name text not null,
    mobile_number text not null,
    gender text default '' not null,
    dob text default '' not null,
    join_date text default '' not null,
    profile_image text,
    qr_code_data text,
    batch_id bigint,
    created_at timestamptz default now() not null,
    updated_at timestamptz default now() not null,
    is_deleted boolean default false not null,
    primary key (id, created_by),
    foreign key (batch_id, created_by) references public.batches(batch_id, created_by) on delete set null
);

-- =========================================================================
-- INDEXES & TRIGGERS (Optimization & Automation)
-- =========================================================================

-- Create indexes for performance on foreign keys and search operations
create index idx_users_is_deleted on public.users(is_deleted);
create index idx_batches_created_by on public.batches(created_by);
create index idx_batches_is_deleted on public.batches(is_deleted);
create index idx_students_batch_id on public.students(batch_id);
create index idx_students_created_by on public.students(created_by);
create index idx_students_is_deleted on public.students(is_deleted);

-- Auto-update updated_at timestamp function
create or replace function update_updated_at_column()
returns trigger as $$
begin
    new.updated_at = now();
    return new;
end;
$$ language plpgsql;

-- Apply updated_at trigger to tables
create trigger set_users_updated_at before update on public.users for each row execute procedure update_updated_at_column();
create trigger set_batches_updated_at before update on public.batches for each row execute procedure update_updated_at_column();
create trigger set_students_updated_at before update on public.students for each row execute procedure update_updated_at_column();

-- Automatically create user profile when user registers via Supabase Auth
create or replace function public.handle_new_user()
returns trigger as $$
begin
    insert into public.users (id, full_name, email, mobile_number, created_at, updated_at, is_deleted)
    values (
        new.id,
        coalesce(new.raw_user_meta_data->>'full_name', 'Anonymous User'),
        new.email,
        coalesce(new.raw_user_meta_data->>'mobile_number', ''),
        now(),
        now(),
        false
    );
    return new;
end;
$$ language plpgsql security definer;

create trigger on_auth_user_created
    after insert on auth.users
    for each row execute procedure public.handle_new_user();

-- Enable RLS on all tables
alter table public.users enable row level security;
alter table public.batches enable row level security;
alter table public.students enable row level security;

-- =========================================================================
-- RLS Policies for USERS (Profiles)
-- =========================================================================
create policy "Allow profile view for authenticated users" 
    on public.users for select 
    to authenticated 
    using (true);

create policy "Allow profile updates for own user" 
    on public.users for update 
    to authenticated 
    using (auth.uid() = id);

-- =========================================================================
-- RLS Policies for BATCHES
-- =========================================================================
create policy "Allow CRUD for batches of authenticated owner"
    on public.batches for all
    to authenticated
    using (auth.uid() = created_by)
    with check (auth.uid() = created_by);

-- =========================================================================
-- RLS Policies for STUDENTS
-- =========================================================================
create policy "Allow CRUD for students of authenticated owner"
    on public.students for all
    to authenticated
    using (auth.uid() = created_by)
    with check (auth.uid() = created_by);
