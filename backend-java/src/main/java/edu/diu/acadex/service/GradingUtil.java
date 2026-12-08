package edu.diu.acadex.service;

import edu.diu.acadex.entity.AssessmentPlan;
import edu.diu.acadex.entity.Mark;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class GradingUtil {

    private GradingUtil() {}

    public static void validateAndRecalculate(Mark mark, AssessmentPlan plan) {
        BigDecimal maxQuiz = plan != null ? plan.getQuiz() : BigDecimal.valueOf(15.00);
        BigDecimal maxAsgn = plan != null ? plan.getAssignment() : BigDecimal.valueOf(5.00);
        BigDecimal maxMid = plan != null ? plan.getMidterm() : BigDecimal.valueOf(25.00);
        BigDecimal maxFin = plan != null ? plan.getFinalExam() : BigDecimal.valueOf(40.00);
        BigDecimal maxPres = plan != null ? plan.getPresentation() : BigDecimal.valueOf(8.00);
        BigDecimal maxAtt = plan != null ? plan.getAttendance() : BigDecimal.valueOf(7.00);

        BigDecimal quiz = requireInRange("quiz", mark.getQuiz(), maxQuiz);
        BigDecimal asgn = requireInRange("assignment", mark.getAssignment(), maxAsgn);
        BigDecimal mid = requireInRange("midterm", mark.getMidterm(), maxMid);
        BigDecimal fin = requireInRange("finalExam", mark.getFinalExam(), maxFin);
        BigDecimal pres = requireInRange("presentation", mark.getPresentation(), maxPres);
        BigDecimal att = requireInRange("attendance", mark.getAttendance(), maxAtt);

        mark.setQuiz(quiz);
        mark.setAssignment(asgn);
        mark.setMidterm(mid);
        mark.setFinalExam(fin);
        mark.setPresentation(pres);
        mark.setAttendance(att);

        BigDecimal total = quiz.add(asgn).add(mid).add(fin).add(pres).add(att).setScale(2, RoundingMode.HALF_UP);
        if ("LAB".equalsIgnoreCase(mark.getCourse() != null ? mark.getCourse().getCourseType() : "")) {
            BigDecimal lt = requireInRange("labTask", mark.getLabTask(), BigDecimal.valueOf(100));
            BigDecimal lr = requireInRange("labReport", mark.getLabReport(), BigDecimal.valueOf(100));
            BigDecimal lp = requireInRange("labPerformance", mark.getLabPerformance(), BigDecimal.valueOf(100));
            BigDecimal le = requireInRange("labEvaluation", mark.getLabEvaluation(), BigDecimal.valueOf(100));
            mark.setLabTask(lt);
            mark.setLabReport(lr);
            mark.setLabPerformance(lp);
            mark.setLabEvaluation(le);
            BigDecimal labSum = lt.add(lr).add(lp).add(le).setScale(2, RoundingMode.HALF_UP);
            if (labSum.compareTo(BigDecimal.ZERO) > 0 && labSum.compareTo(BigDecimal.valueOf(100)) <= 0 && total.compareTo(BigDecimal.ZERO) == 0) {
                total = labSum;
            }
        }
        mark.setTotalMarks(total);

        double t = total.doubleValue();
        String letter;
        double gp;
        if (t >= 80.0) { letter = "A+"; gp = 4.00; }
        else if (t >= 75.0) { letter = "A"; gp = 3.75; }
        else if (t >= 70.0) { letter = "A-"; gp = 3.50; }
        else if (t >= 65.0) { letter = "B+"; gp = 3.25; }
        else if (t >= 60.0) { letter = "B"; gp = 3.00; }
        else if (t >= 55.0) { letter = "B-"; gp = 2.75; }
        else if (t >= 50.0) { letter = "C+"; gp = 2.50; }
        else if (t >= 45.0) { letter = "C"; gp = 2.25; }
        else if (t >= 40.0) { letter = "D"; gp = 2.00; }
        else { letter = "F"; gp = 0.00; }

        mark.setLetterGrade(letter);
        mark.setGradePoint(BigDecimal.valueOf(gp).setScale(2, RoundingMode.HALF_UP));
    }

    private static BigDecimal requireInRange(String field, BigDecimal value, BigDecimal max) {
        BigDecimal v = value != null ? value.setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        if (v.compareTo(BigDecimal.ZERO) < 0 || v.compareTo(max) > 0) {
            throw new IllegalArgumentException(
                    String.format("Validation error: '%s' mark (%s) must be between 0 and %s.",
                            field, v.toPlainString(), max.toPlainString()));
        }
        return v;
    }
}
