create extension if not exists "pgcrypto";
create extension if not exists "btree_gist";

create table if not exists public.profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  email text not null,
  full_name text not null,
  role text not null default 'patient' check (role in ('admin', 'doctor', 'receptionist', 'nurse', 'patient')),
  created_at timestamptz not null default now()
);

create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  insert into public.profiles (id, email, full_name, role)
  values (
    new.id,
    new.email,
    coalesce(new.raw_user_meta_data->>'full_name', 'User'),
    'patient'
  )
  on conflict (id) do nothing;
  return new;
end;
$$;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
  after insert on auth.users
  for each row execute function public.handle_new_user();

create table if not exists public.doctors (
  id uuid primary key default gen_random_uuid(),
  user_id uuid references public.profiles(id) on delete set null,
  full_name text not null,
  specialization text not null,
  created_at timestamptz not null default now()
);

create table if not exists public.patients (
  id uuid primary key default gen_random_uuid(),
  mrn text unique not null,
  full_name text not null,
  triage_rank int not null default 3 check (triage_rank between 1 and 5),
  created_at timestamptz not null default now()
);

create table if not exists public.appointments (
  id uuid primary key default gen_random_uuid(),
  doctor_id uuid not null references public.doctors(id) on delete cascade,
  patient_id uuid not null references public.patients(id) on delete cascade,
  starts_at timestamptz not null,
  ends_at timestamptz not null,
  status text not null default 'scheduled' check (status in ('scheduled', 'completed', 'cancelled')),
  reason text,
  constraint valid_window check (ends_at > starts_at),
  constraint no_doctor_overlap exclude using gist (
    doctor_id with =,
    tstzrange(starts_at, ends_at) with &&
  ) where (status = 'scheduled')
);

create table if not exists public.medical_records (
  id uuid primary key default gen_random_uuid(),
  patient_id uuid not null references public.patients(id) on delete cascade,
  author_id uuid references public.profiles(id),
  diagnosis text not null,
  notes text,
  created_at timestamptz not null default now()
);

create table if not exists public.audit_logs (
  id bigserial primary key,
  actor_id uuid,
  table_name text not null,
  record_id text,
  action text not null,
  changed_at timestamptz not null default now()
);

create or replace function public.log_meditrack_audit()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
declare
  rec_id text;
begin
  if (tg_op = 'DELETE') then
    rec_id := old.id::text;
    insert into public.audit_logs (actor_id, table_name, record_id, action)
    values (auth.uid(), tg_table_name, rec_id, tg_op);
    return old;
  else
    rec_id := new.id::text;
    insert into public.audit_logs (actor_id, table_name, record_id, action)
    values (auth.uid(), tg_table_name, rec_id, tg_op);
    return new;
  end if;
end;
$$;

drop trigger if exists audit_doctors on public.doctors;
create trigger audit_doctors after insert or update or delete on public.doctors
  for each row execute function public.log_meditrack_audit();

drop trigger if exists audit_patients on public.patients;
create trigger audit_patients after insert or update or delete on public.patients
  for each row execute function public.log_meditrack_audit();

drop trigger if exists audit_appointments on public.appointments;
create trigger audit_appointments after insert or update or delete on public.appointments
  for each row execute function public.log_meditrack_audit();

drop trigger if exists audit_medical_records on public.medical_records;
create trigger audit_medical_records after insert or update or delete on public.medical_records
  for each row execute function public.log_meditrack_audit();
