alter table public.profiles enable row level security;
alter table public.doctors enable row level security;
alter table public.patients enable row level security;
alter table public.appointments enable row level security;
alter table public.medical_records enable row level security;
alter table public.audit_logs enable row level security;

create or replace function public.current_user_role()
returns text
language sql
stable
security definer
set search_path = public
as $$
  select role from public.profiles where id = auth.uid();
$$;

-- PROFILES
drop policy if exists "profiles_select" on public.profiles;
create policy "profiles_select" on public.profiles
  for select using (auth.uid() = id or public.current_user_role() = 'admin');

drop policy if exists "profiles_admin_update" on public.profiles;
create policy "profiles_admin_update" on public.profiles
  for update using (public.current_user_role() = 'admin')
  with check (public.current_user_role() = 'admin');

-- DOCTORS
drop policy if exists "doctors_select" on public.doctors;
create policy "doctors_select" on public.doctors
  for select using (auth.role() = 'authenticated');

drop policy if exists "doctors_admin_write" on public.doctors;
create policy "doctors_admin_write" on public.doctors
  for all using (public.current_user_role() = 'admin')
  with check (public.current_user_role() = 'admin');

drop policy if exists "doctors_self_update" on public.doctors;
create policy "doctors_self_update" on public.doctors
  for update using (user_id = auth.uid() and public.current_user_role() = 'doctor')
  with check (user_id = auth.uid());

-- PATIENTS
drop policy if exists "patients_select" on public.patients;
create policy "patients_select" on public.patients
  for select using (public.current_user_role() in ('admin', 'receptionist', 'nurse', 'doctor'));

drop policy if exists "patients_insert" on public.patients;
create policy "patients_insert" on public.patients
  for insert with check (public.current_user_role() in ('admin', 'receptionist', 'nurse'));

drop policy if exists "patients_update" on public.patients;
create policy "patients_update" on public.patients
  for update using (public.current_user_role() in ('admin', 'receptionist', 'nurse'))
  with check (public.current_user_role() in ('admin', 'receptionist', 'nurse'));

drop policy if exists "patients_delete" on public.patients;
create policy "patients_delete" on public.patients
  for delete using (public.current_user_role() = 'admin');

-- APPOINTMENTS
drop policy if exists "appointments_select" on public.appointments;
create policy "appointments_select" on public.appointments
  for select using (public.current_user_role() in ('admin', 'receptionist', 'nurse', 'doctor'));

drop policy if exists "appointments_insert" on public.appointments;
create policy "appointments_insert" on public.appointments
  for insert with check (public.current_user_role() in ('admin', 'receptionist'));

drop policy if exists "appointments_update" on public.appointments;
create policy "appointments_update" on public.appointments
  for update using (public.current_user_role() in ('admin', 'receptionist', 'doctor'))
  with check (public.current_user_role() in ('admin', 'receptionist', 'doctor'));

drop policy if exists "appointments_delete" on public.appointments;
create policy "appointments_delete" on public.appointments
  for delete using (public.current_user_role() in ('admin', 'receptionist'));

-- MEDICAL RECORDS
drop policy if exists "records_select" on public.medical_records;
create policy "records_select" on public.medical_records
  for select using (public.current_user_role() in ('admin', 'nurse', 'doctor'));

drop policy if exists "records_insert" on public.medical_records;
create policy "records_insert" on public.medical_records
  for insert with check (public.current_user_role() in ('admin', 'nurse', 'doctor'));

drop policy if exists "records_update" on public.medical_records;
create policy "records_update" on public.medical_records
  for update using (public.current_user_role() in ('admin', 'doctor'))
  with check (public.current_user_role() in ('admin', 'doctor'));

drop policy if exists "records_delete" on public.medical_records;
create policy "records_delete" on public.medical_records
  for delete using (public.current_user_role() = 'admin');

-- AUDIT LOGS
drop policy if exists "audit_admin_read" on public.audit_logs;
create policy "audit_admin_read" on public.audit_logs
  for select using (public.current_user_role() = 'admin');
