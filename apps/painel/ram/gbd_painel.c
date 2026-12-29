/* GBDroid: encurta as esperas do painel lcd_gt911_mipi_ab021 somente na RAM (kernel 5.4.161).
 * Troca dois ponteiros do sprd-drm por copias ajustadas. So age se tudo bater com o original. */
typedef unsigned int u32; typedef unsigned char u8; typedef unsigned long ul;
extern int printk(const char *f, ...);
extern void *__kmalloc(ul size, u32 flags);
extern void kfree(const void *p);
extern void *of_find_node_opts_by_path(const char *path, const char **opts);
extern void *of_drm_find_panel(const void *np);
#define P(type, off) (*(volatile type *)((u8 *)panel + (off)))
#define RST_N 0x170
#define RST_P 0x178
#define CMD_P 0x190
#define CMD_N 0x1f0
#define KERN(p) ((ul)(p) >= 0xffff000000000000UL && (ul)(p) < 0xfffffffffffff000UL)
static u8 *panel; static u32 *rst0; static u8 *cmd0;	/* panel = drm_panel; deslocamentos relativos a ele */
static const u32 rst_orig[6] = {1,50, 0,50, 1,120};
static const u8 fim_orig[12] = {5,200,0,2,0x11,0, 5,100,0,2,0x29,0};

__attribute__((used, section(".text"))) int init_module(void)
{
	void *np = of_find_node_opts_by_path("/lcds/lcd_gt911_mipi_ab021", 0);
	u32 *r; u8 *c; int i;
	if (!np) { printk("\0014gbd_painel: no ausente\n"); return -19; }
	panel = of_drm_find_panel(np);
	if (!KERN(panel)) { printk("\0014gbd_painel: painel ausente\n"); return -19; }
	if (P(int, RST_N) != 3 || P(int, CMD_N) != 876) goto difere;
	rst0 = (u32 *)P(ul, RST_P); cmd0 = (u8 *)P(ul, CMD_P);
	if (!KERN(rst0) || !KERN(cmd0)) goto difere;
	for (i = 0; i < 6; i++) if (((volatile u32 *)rst0)[i] != rst_orig[i]) goto difere;
	for (i = 0; i < 12; i++) if (((volatile u8 *)cmd0)[864 + i] != fim_orig[i]) goto difere;
	r = __kmalloc(24, 0xcc0); c = __kmalloc(876, 0xcc0);
	if (!r || !c) { kfree(r); kfree(c); return -12; }
	for (i = 0; i < 6; i++) ((volatile u32 *)r)[i] = rst0[i];
	for (i = 0; i < 876; i++) ((volatile u8 *)c)[i] = cmd0[i];
	r[1] = 10; r[3] = 10;		/* reset: 50/50 -> 10/10 ms; os 120 ms finais ficam */
	c[865] = 120; c[871] = 20;	/* Sleep Out 200 -> 120; Display On 100 -> 20 */
	__asm__ volatile("dsb ish" ::: "memory");
	P(u32 *, RST_P) = r; P(u8 *, CMD_P) = c;
	printk("\0016gbd_painel: esperas 520 -> 280 ms\n");
	return 0;
difere:
	printk("\0014gbd_painel: tabela diferente, nada alterado\n");
	return -22;
}
/* As copias nao sao liberadas: o driver pode estar lendo (900 bytes). */
__attribute__((used, section(".text"))) void cleanup_module(void)
{
	P(u32 *, RST_P) = rst0; P(u8 *, CMD_P) = cmd0;
	__asm__ volatile("dsb ish" ::: "memory");
	printk("\0016gbd_painel: esperas originais\n");
}
/* O kernel (CFI) valida init/exit por esta funcao do proprio modulo. */
__attribute__((used, aligned(4096))) void __cfi_check(ul id, void *p, void *d) { }

#define INFO(n, s) static const char n[] __attribute__((used, section(".modinfo"), aligned(1))) = s
INFO(i1, "license=GPL v2"); INFO(i2, "depends="); INFO(i3, "name=gbd_painel");
INFO(i4, "vermagic=5.4.161 SMP preempt mod_unload modversions aarch64");
struct ver { ul crc; char name[56]; };
static const struct ver vers[] __attribute__((used, section("__versions"))) = {
	{0x2f279e7b, "module_layout"}, {0xc5850110, "printk"}, {0xeb233a45, "__kmalloc"}, {0x37a0cba, "kfree"},
	{0x5cf2acde, "of_find_node_opts_by_path"}, {0xd75abf63, "of_drm_find_panel"},
};
struct mod { u8 a[0x18]; char name[56]; u8 b[0x178-0x50]; int (*init)(void); u8 c[0x338-0x180]; void (*exit)(void); u8 d[0x380-0x340]; };
_Static_assert(sizeof(struct mod) == 0x380, "tamanho");
struct mod __this_module __attribute__((used, section(".gnu.linkonce.this_module"), aligned(64))) =
	{ .name = "gbd_painel", .init = init_module, .exit = cleanup_module };
__asm__(".section .plt,\"ax\",@nobits\n.byte 0\n.section .init.plt,\"ax\",@nobits\n.byte 0\n"
	".section .text.ftrace_trampoline,\"ax\",@nobits\n.byte 0\n.previous\n");
