package net.tay.bodcontroller.test;

public final class TestMain {
    private TestMain() {
    }

    public static void main(String[] args) {
        System.out.println("== logic + flight simulation");
        int failed = T.run(LookRouterTest.class, MoveMirrorTest.class, FlightSimTest.class);
        if (System.getProperty("contract.modjar") != null) {
            System.out.println("== contract checks against the installed jars");
            failed += T.run(ContractTest.class);
        }
        System.exit(failed == 0 ? 0 : 1);
    }
}
