module mem_256x8(
    input  [7:0] R0_addr,
    input        R0_en,
    input        R0_clk,

    output [7:0] R0_data,

    input  [7:0] W0_addr,
    input        W0_en,
    input        W0_clk,
    input  [7:0] W0_data
);

    reg [7:0] Memory [0:255];

    // Memory initialization
    initial begin
        $readmemh("mem_init.hex", Memory, 0, 255);
    end

    // Synchronous write
    always @(posedge W0_clk) begin
        if (W0_en)
            Memory[W0_addr] <= W0_data;
    end

    // Asynchronous read
    assign R0_data = R0_en ? Memory[R0_addr] : 8'bx;

endmodule
