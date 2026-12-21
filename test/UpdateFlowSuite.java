package com.nethud.app;

import java.util.concurrent.atomic.AtomicReference;

public final class UpdateFlowSuite {
    private static int checks;
    private static void check(boolean yes) { checks++;if(!yes)throw new AssertionError("case "+checks); }
    public static void main(String[] args) {
        check(UpdateFlow.permissionReturn(true,"permission",true)==UpdateFlow.CONTINUE);
        check(UpdateFlow.permissionReturn(true,"permission",false)==UpdateFlow.READY);
        check(UpdateFlow.permissionReturn(false,"permission",true)==UpdateFlow.READY);
        check(UpdateFlow.permissionReturn(false,"permission",false)==UpdateFlow.READY);
        check(UpdateFlow.permissionReturn(false,"ready",true)==UpdateFlow.NONE);
        AtomicReference<String> operation=new AtomicReference<>("checking");
        AtomicReference<String> status=new AtomicReference<>("available");
        boolean[] repainted={false};
        UpdateFlow.finish(operation,()->{
            check("idle".equals(operation.get()));
            check("available".equals(status.get()));
            repainted[0]=true;
        });
        check(repainted[0]);
        operation.set("downloading");
        UpdateFlow.finish(operation,()->check("idle".equals(operation.get())));
        operation.set("installing");
        UpdateFlow.finish(operation,()->check("idle".equals(operation.get())));
        int[] effects={0}, finished={0};
        UpdateFlow.CheckHandle stopped=new UpdateFlow.CheckHandle(()->finished[0]++);
        stopped.stop();
        check(!stopped.apply(()->effects[0]++));
        stopped.finish();
        check(effects[0]==0 && finished[0]==0);
        UpdateFlow.CheckHandle live=new UpdateFlow.CheckHandle(()->finished[0]++);
        check(live.apply(()->effects[0]++));
        live.stop();
        check(!live.stopped());
        live.finish();
        check(effects[0]==1 && finished[0]==1);
        System.out.println("Update flow: "+checks+" PASS");
    }
}
