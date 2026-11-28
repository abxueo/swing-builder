import com.swingbuilder.ai.Json;

public class JsonTest {
    static int pass = 0, fail = 0;
    static void check(String n, boolean ok, String d) {
        if (ok) { pass++; System.out.println("  PASS  " + n + (d==null?"":"  ("+d+")")); }
        else { fail++; System.out.println("  FAIL  " + n + (d==null?"":"  -> "+d)); }
    }
    public static void main(String[] a) {
        String j = "{\"a\":1,\"b\":\"x\\ny\",\"c\":[1,2],\"d\":{\"e\":true},\"f\":null}";
        java.util.Map<String,Object> m = Json.parseObject(j);
        check("数字", m.get("a").equals(1.0), String.valueOf(m.get("a")));
        check("转义换行", "x\ny".equals(m.get("b")), m.get("b").toString().replace("\n","\\n"));
        check("数组", Json.arr(m,"c").size()==2, String.valueOf(Json.arr(m,"c")));
        check("嵌套对象", Json.obj(m,"d").get("e").equals(Boolean.TRUE), "");
        check("null", m.get("f")==null && m.containsKey("f"), "");
        // 回写再解析
        String w = Json.write(m);
        java.util.Map<String,Object> m2 = Json.parseObject(w);
        check("往返一致", m2.get("a").equals(1.0) && "x\ny".equals(m2.get("b")), "");
        // 中文
        String cn = "{\"msg\":\"生成成功，共 3 行\"}";
        check("中文解析", "生成成功，共 3 行".equals(Json.parseObject(cn).get("msg")), "");
        check("中文回写", Json.write(Json.parseObject(cn)).contains("生成成功"), "");
        // 真实 openai 响应
        String resp = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"System.out.println(1);\"}}]}";
        java.util.Map<String,Object> r = Json.parseObject(resp);
        java.util.List<Object> ch = Json.arr(r,"choices");
        @SuppressWarnings("unchecked")
        java.util.Map<String,Object> c0 = (java.util.Map<String,Object>) ch.get(0);
        check("解析 choices[0].message.content",
            "System.out.println(1);".equals(Json.str(Json.obj(c0,"message"),"content",null)), "");
        System.out.println("\n 通过: " + pass + "  失败: " + fail);
        System.exit(fail>0?1:0);
    }
}
