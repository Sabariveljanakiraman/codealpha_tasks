import java.util.ArrayList;
import java.util.Scanner;

public class StudentGradeTracker {

    // Inner class for Student
    static class Student {
        String name;
        ArrayList<Integer> grades;

        Student(String name) {
            this.name = name;
            this.grades = new ArrayList<>();
        }

        void addGrade(int grade) {
            grades.add(grade);
        }

        double getAverage() {
            int sum = 0;
            for (int g : grades) {
                sum += g;
            }
            return grades.size() > 0 ? (double) sum / grades.size() : 0.0;
        }

        int getHighest() {
            int max = Integer.MIN_VALUE;
            for (int g : grades) {
                if (g > max) max = g;
            }
            return max == Integer.MIN_VALUE ? 0 : max;
        }

        int getLowest() {
            int min = Integer.MAX_VALUE;
            for (int g : grades) {
                if (g < min) min = g;
            }
            return min == Integer.MAX_VALUE ? 0 : min;
        }
    }

    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        ArrayList<Student> students = new ArrayList<>();

        System.out.println("===== Student Grade Tracker =====");

        while (true) {
            System.out.println("\nMenu:");
            System.out.println("1. Add Student");
            System.out.println("2. Add Grade for Student");
            System.out.println("3. View Summary Report");
            System.out.println("4. Exit");
            System.out.print("Enter choice: ");
            int choice = sc.nextInt();
            sc.nextLine(); // consume newline

            switch (choice) {
                case 1:
                    System.out.print("Enter student name: ");
                    String name = sc.nextLine();
                    students.add(new Student(name));
                    System.out.println("Student added successfully!");
                    break;

                case 2:
                    if (students.isEmpty()) {
                        System.out.println("No students available. Add a student first!");
                        break;
                    }
                    System.out.println("Select student:");
                    for (int i = 0; i < students.size(); i++) {
                        System.out.println((i + 1) + ". " + students.get(i).name);
                    }
                    int idx = sc.nextInt() - 1;
                    if (idx < 0 || idx >= students.size()) {
                        System.out.println("Invalid student selection!");
                        break;
                    }
                    System.out.print("Enter grade (0-100): ");
                    int grade = sc.nextInt();
                    if (grade < 0 || grade > 100) {
                        System.out.println("Invalid grade. Must be between 0-100.");
                        break;
                    }
                    students.get(idx).addGrade(grade);
                    System.out.println("Grade added successfully!");
                    break;

                case 3:
                    System.out.println("\n===== Summary Report =====");
                    for (Student s : students) {
                        System.out.println("Student: " + s.name);
                        System.out.println("Grades: " + s.grades);
                        System.out.printf("Average: %.2f\n", s.getAverage());
                        System.out.println("Highest: " + s.getHighest());
                        System.out.println("Lowest: " + s.getLowest());
                        System.out.println("---------------------------");
                    }
                    break;

                case 4:
                    System.out.println("Exiting... Goodbye!");
                    sc.close();
                    return;

                default:
                    System.out.println("Invalid choice. Try again.");
            }
        }
    }
}
