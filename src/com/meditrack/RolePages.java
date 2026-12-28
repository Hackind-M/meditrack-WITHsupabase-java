package com.meditrack;

import com.meditrack.MediTrackApp.Session;
import com.meditrack.MediTrackApp.SupabaseClient;
import java.util.EnumSet;
import java.util.Scanner;
import java.util.Set;

public class RolePages {

    public enum Role {
        ADMIN, RECEPTIONIST, NURSE, DOCTOR, PATIENT;

        public static Role from(String raw) {
            if (raw == null) return PATIENT;
            return switch (raw.trim().toLowerCase()) {
                case "admin" -> ADMIN;
                case "receptionist" -> RECEPTIONIST;
                case "nurse" -> NURSE;
                case "doctor" -> DOCTOR;
                default -> PATIENT;
            };
        }
    }

    public enum Permission {
        MANAGE_USERS,
        MANAGE_DOCTORS,
        MANAGE_PATIENTS,
        UPDATE_TRIAGE,
        BOOK_APPOINTMENTS,
        COMPLETE_APPOINTMENTS,
        WRITE_INTAKE_NOTES,
        WRITE_DIAGNOSIS,
        VIEW_AUDIT_LOGS
    }

    public static Set<Permission> permissionsFor(Role role) {
        return switch (role) {
            case ADMIN -> EnumSet.allOf(Permission.class);
            case RECEPTIONIST -> EnumSet.of(
                Permission.MANAGE_PATIENTS,
                Permission.BOOK_APPOINTMENTS
            );
            case NURSE -> EnumSet.of(
                Permission.MANAGE_PATIENTS,
                Permission.UPDATE_TRIAGE,
                Permission.WRITE_INTAKE_NOTES
            );
            case DOCTOR -> EnumSet.of(
                Permission.COMPLETE_APPOINTMENTS,
                Permission.WRITE_DIAGNOSIS
            );
            case PATIENT -> EnumSet.noneOf(Permission.class);
        };
    }

    public static void openLoggedInPage(SupabaseClient client, Session session, Scanner sc) {
        Role role = Role.from(session.role());
        Set<Permission> perms = permissionsFor(role);

        while (true) {
            System.out.println("\n================ " + role + " PORTAL ================");
            System.out.println("Signed in: " + session.email() + " | Permissions: " + perms);

            switch (role) {
                case ADMIN -> printAdminMenu();
                case RECEPTIONIST -> printReceptionistMenu();
                case NURSE -> printNurseMenu();
                case DOCTOR -> printDoctorMenu();
                case PATIENT -> printPatientMenu();
            }
            System.out.println("0) Logout");
            System.out.print("> ");
            String choice = sc.nextLine().trim();
            if ("0".equals(choice)) return;

            try {
                dispatch(role, perms, choice, client, session, sc);
            } catch (Exception e) {
                System.err.println("Action blocked/failed: " + e.getMessage());
            }
        }
    }

    private static void printAdminMenu() {
        System.out.println("1) Add Doctor   2) List Doctors   3) Promote/Change User Role");
        System.out.println("4) Delete Patient   5) View Audit Logs");
    }

    private static void printReceptionistMenu() {
        System.out.println("1) Register Patient   2) List Doctors   3) Book Appointment   4) Cancel/Reschedule");
    }

    private static void printNurseMenu() {
        System.out.println("1) Register/Update Patient   2) Update Triage Rank   3) Record Intake Vitals");
    }

    private static void printDoctorMenu() {
        System.out.println("1) List Doctors   2) Write Diagnosis & Prescription   3) Mark Appointment Completed");
    }

    private static void printPatientMenu() {
        System.out.println("1) View Doctors (Read-only)");
    }

    private static void dispatch(Role role, Set<Permission> perms, String choice,
                                 SupabaseClient client, Session session, Scanner sc) throws Exception {
        switch (role) {
            case ADMIN -> {
                switch (choice) {
                    case "1" -> {
                        require(perms, Permission.MANAGE_DOCTORS);
                        System.out.print("Doctor name: "); String name = sc.nextLine().trim();
                        System.out.print("Specialization: "); String spec = sc.nextLine().trim();
                        client.addDoctor(session, name, spec);
                    }
                    case "2" -> System.out.println(client.listDoctors(session));
                    case "3" -> {
                        require(perms, Permission.MANAGE_USERS);
                        System.out.print("Target user UUID: "); String uid = sc.nextLine().trim();
                        System.out.print("New role (admin/receptionist/nurse/doctor/patient): ");
                        String newRole = sc.nextLine().trim();
                        client.updateUserRole(session, uid, newRole);
                    }
                    case "4" -> {
                        require(perms, Permission.MANAGE_PATIENTS);
                        System.out.print("Patient UUID to delete: "); String pid = sc.nextLine().trim();
                        client.deletePatient(session, pid);
                    }
                    case "5" -> {
                        require(perms, Permission.VIEW_AUDIT_LOGS);
                        System.out.println(client.listAuditLogs(session));
                    }
                    default -> System.out.println("Unknown option.");
                }
            }
            case RECEPTIONIST -> {
                switch (choice) {
                    case "1" -> {
                        require(perms, Permission.MANAGE_PATIENTS);
                        System.out.print("MRN: "); String mrn = sc.nextLine().trim();
                        System.out.print("Patient name: "); String name = sc.nextLine().trim();
                        System.out.print("Triage (1-5): "); int rank = Integer.parseInt(sc.nextLine().trim());
                        client.addPatient(session, mrn, name, rank);
                    }
                    case "2" -> System.out.println(client.listDoctors(session));
                    case "3" -> {
                        require(perms, Permission.BOOK_APPOINTMENTS);
                        System.out.print("Doctor UUID: "); String d = sc.nextLine().trim();
                        System.out.print("Patient UUID: "); String p = sc.nextLine().trim();
                        System.out.print("Start ISO: "); String s = sc.nextLine().trim();
                        System.out.print("End ISO: "); String e = sc.nextLine().trim();
                        System.out.print("Reason: "); String r = sc.nextLine().trim();
                        client.bookAppointment(session, d, p, s, e, r);
                    }
                    case "4" -> {
                        require(perms, Permission.BOOK_APPOINTMENTS);
                        System.out.print("Appointment UUID: "); String aid = sc.nextLine().trim();
                        System.out.print("New status (scheduled/cancelled): "); String st = sc.nextLine().trim();
                        client.updateAppointmentStatus(session, aid, st);
                    }
                    default -> System.out.println("Unknown option.");
                }
            }
            case NURSE -> {
                switch (choice) {
                    case "1" -> {
                        require(perms, Permission.MANAGE_PATIENTS);
                        System.out.print("MRN: "); String mrn = sc.nextLine().trim();
                        System.out.print("Patient name: "); String name = sc.nextLine().trim();
                        System.out.print("Triage (1-5): "); int rank = Integer.parseInt(sc.nextLine().trim());
                        client.addPatient(session, mrn, name, rank);
                    }
                    case "2" -> {
                        require(perms, Permission.UPDATE_TRIAGE);
                        System.out.print("Patient UUID: "); String pid = sc.nextLine().trim();
                        System.out.print("New triage rank (1-5): "); int rank = Integer.parseInt(sc.nextLine().trim());
                        client.updatePatientTriage(session, pid, rank);
                    }
                    case "3" -> {
                        require(perms, Permission.WRITE_INTAKE_NOTES);
                        System.out.print("Patient UUID: "); String pid = sc.nextLine().trim();
                        System.out.print("Vitals/Intake notes: "); String notes = sc.nextLine().trim();
                        client.addMedicalRecord(session, pid, "INTAKE_VITALS", notes);
                    }
                    default -> System.out.println("Unknown option.");
                }
            }
            case DOCTOR -> {
                switch (choice) {
                    case "1" -> System.out.println(client.listDoctors(session));
                    case "2" -> {
                        require(perms, Permission.WRITE_DIAGNOSIS);
                        System.out.print("Patient UUID: "); String pid = sc.nextLine().trim();
                        System.out.print("Diagnosis: "); String diag = sc.nextLine().trim();
                        System.out.print("Prescription/Notes: "); String notes = sc.nextLine().trim();
                        client.addMedicalRecord(session, pid, diag, notes);
                    }
                    case "3" -> {
                        require(perms, Permission.COMPLETE_APPOINTMENTS);
                        System.out.print("Appointment UUID: "); String aid = sc.nextLine().trim();
                        client.updateAppointmentStatus(session, aid, "completed");
                    }
                    default -> System.out.println("Unknown option.");
                }
            }
            case PATIENT -> {
                if ("1".equals(choice)) System.out.println(client.listDoctors(session));
                else System.out.println("Patients have read-only portal access.");
            }
        }
    }

    private static void require(Set<Permission> perms, Permission needed) {
        if (!perms.contains(needed)) {
            throw new SecurityException("Missing permission: " + needed);
        }
    }
}
